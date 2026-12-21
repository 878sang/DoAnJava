package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.ExamTextImportService;
import com.doan.service.FileStorageService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.*;

@Controller
@RequestMapping("/teacher")
@RequiredArgsConstructor
public class TeacherController {

    private final UserRepository userRepo;
    private final SchoolClassRepository classRepo;
    private final FolderRepository folderRepo;
    private final DocumentRepository docRepo;
    private final CourseRepository courseRepo;
    private final CourseChapterRepository chapterRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final LessonProgressRepository progressRepo;
    private final VideoInteractionRepository interactionRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamRepository examRepo;
    private final QuestionRepository questionRepo;
    private final QuestionOptionRepository optionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final HomeworkRepository homeworkRepo;
    private final HomeworkSubmissionRepository submissionRepo;
    private final FileStorageService fileStorageService;
    private final ExamTextImportService examTextImportService;

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }

    // ==================== 1. TỔNG QUAN GIÁO VIÊN ====================

    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    public String dashboard(HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<SchoolClass> classes = classRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Course> courses = courseRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Exam> exams = examRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Homework> homeworks = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Document> docs = docRepo.findByTeacherOrderByCreatedAtDesc(teacher);

        model.addAttribute("classCount", classes.size());
        model.addAttribute("courseCount", courses.size());
        model.addAttribute("examCount", exams.size());
        model.addAttribute("homeworkCount", homeworks.size());
        model.addAttribute("docCount", docs.size());
        model.addAttribute("recentExams", exams.stream().limit(5).toList());
        model.addAttribute("recentHomeworks", homeworks.stream().limit(5).toList());
        return "teacher/dashboard";
    }

    // ==================== 2. QUẢN LÝ LỚP HỌC & CHI TIẾT LỚP ====================

    @GetMapping("/classes")
    @Transactional(readOnly = true)
    public String classes(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/classes";
    }

    @PostMapping("/classes")
    public String createClass(@RequestParam String className,
                              @RequestParam(required = false) String academicYear,
                              HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        String code = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        classRepo.save(SchoolClass.builder()
                .teacher(teacher)
                .className(className.trim())
                .academicYear(academicYear != null && !academicYear.isBlank() ? academicYear.trim() : "2026 - 2027")
                .joinCode(code)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo lớp học \"" + className + "\" (Mã tham gia: " + code + ").");
        return "redirect:/teacher/classes";
    }

    @GetMapping("/classes/{id}")
    @Transactional(readOnly = true)
    public String classDetail(@PathVariable Long id, Model model) {
        SchoolClass cls = classRepo.findById(id).orElseThrow();
        model.addAttribute("schoolClass", cls);
        model.addAttribute("classExams", examRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        model.addAttribute("classHomeworks", homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        return "teacher/class-detail";
    }

    @PostMapping("/classes/{id}/update")
    public String updateClass(@PathVariable Long id,
                              @RequestParam String className,
                              @RequestParam(required = false) String academicYear,
                              RedirectAttributes ra) {
        SchoolClass cls = classRepo.findById(id).orElseThrow();
        cls.setClassName(className.trim());
        cls.setAcademicYear(academicYear);
        classRepo.save(cls);
        ra.addFlashAttribute("successMessage", "Đã cập nhật thông tin lớp học.");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/students/{studentId}/remove")
    @Transactional
    public String removeStudentFromClass(@PathVariable Long id, @PathVariable Long studentId, RedirectAttributes ra) {
        SchoolClass cls = classRepo.findById(id).orElseThrow();
        cls.getStudents().removeIf(s -> s.getId().equals(studentId));
        classRepo.save(cls);
        ra.addFlashAttribute("warningMessage", "Đã xóa học sinh khỏi lớp.");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/toggle-lock")
    public String toggleLock(@PathVariable Long id, RedirectAttributes ra) {
        SchoolClass cls = classRepo.findById(id).orElseThrow();
        cls.setLocked(!cls.isLocked());
        classRepo.save(cls);
        ra.addFlashAttribute("infoMessage", cls.isLocked() ? "Đã khóa lớp học." : "Đã mở khóa lớp học.");
        return "redirect:/teacher/classes";
    }

    @PostMapping("/classes/{id}/delete")
    public String deleteClass(@PathVariable Long id, RedirectAttributes ra) {
        classRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa lớp học.");
        return "redirect:/teacher/classes";
    }

    // ==================== 3. COURSE STUDIO & VIDEO TƯƠNG TÁC ====================

    @GetMapping("/courses")
    @Transactional(readOnly = true)
    public String courses(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("courses", courseRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/courses";
    }

    @PostMapping("/courses")
    @Transactional
    public String createCourse(@RequestParam String title,
                               @RequestParam(required = false) String subjectName,
                               @RequestParam(required = false) String description,
                               @RequestParam(required = false) Long classId,
                               @RequestParam(defaultValue = "true") boolean isPublic,
                               HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        Course course = courseRepo.save(Course.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .subjectName(subjectName != null && !subjectName.isBlank() ? subjectName.trim() : "Chuyên đề")
                .description(description)
                .isPublic(isPublic)
                .status(Course.Status.PUBLISHED)
                .build());
        chapterRepo.save(CourseChapter.builder().course(course).title("Chương 1: Nội dung trọng tâm").position(1).build());
        ra.addFlashAttribute("successMessage", "Đã tạo khóa học mới.");
        return "redirect:/teacher/courses/" + course.getId();
    }

    @GetMapping("/courses/{id}")
    @Transactional(readOnly = true)
    public String courseDetail(@PathVariable Long id, HttpSession session, Model model) {
        User teacher = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();
        List<CourseLesson> allLessons = lessonRepo.findByCourseOrderByPositionAsc(course);

        Map<Long, List<VideoInteraction>> interactionsByLesson = new HashMap<>();
        Map<Long, List<Document>> docsByLesson = new HashMap<>();
        Map<Long, List<Exam>> examsByLesson = new HashMap<>();
        List<LessonDiscussion> allDiscussions = new ArrayList<>();

        for (CourseLesson ls : allLessons) {
            interactionsByLesson.put(ls.getId(), interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls));
            docsByLesson.put(ls.getId(), docRepo.findByLessonOrderByCreatedAtDesc(ls));
            examsByLesson.put(ls.getId(), examRepo.findByLessonOrderByCreatedAtDesc(ls));
            allDiscussions.addAll(discussionRepo.findByLessonAndParentIsNullOrderByPinnedDescCreatedAtDesc(ls));
        }

        List<CourseEnrollment> enrollments = enrollmentRepo.findByCourseOrderByEnrolledAtDesc(course);
        Map<Long, Long> studentCompletedMap = new HashMap<>();
        for (CourseEnrollment en : enrollments) {
            studentCompletedMap.put(en.getStudent().getId(),
                    progressRepo.countByStudentAndCourseAndCompletedTrue(en.getStudent(), course));
        }

        model.addAttribute("course", course);
        model.addAttribute("allLessons", allLessons);
        model.addAttribute("interactionsByLesson", interactionsByLesson);
        model.addAttribute("docsByLesson", docsByLesson);
        model.addAttribute("examsByLesson", examsByLesson);
        model.addAttribute("discussions", allDiscussions);
        model.addAttribute("enrollments", enrollments);
        model.addAttribute("studentCompletedMap", studentCompletedMap);
        model.addAttribute("teacherExams", examRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("teacherDocs", docRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/course-detail";
    }

    @PostMapping("/courses/{id}/update")
    public String updateCourse(@PathVariable Long id,
                               @RequestParam String title,
                               @RequestParam(required = false) String subjectName,
                               @RequestParam(required = false) String description,
                               @RequestParam(defaultValue = "PUBLISHED") String status,
                               RedirectAttributes ra) {
        Course course = courseRepo.findById(id).orElseThrow();
        course.setTitle(title.trim());
        course.setSubjectName(subjectName);
        course.setDescription(description);
        course.setStatus(Course.Status.valueOf(status));
        courseRepo.save(course);
        ra.addFlashAttribute("successMessage", "Đã cập nhật khóa học.");
        return "redirect:/teacher/courses/" + id;
    }

    @PostMapping("/courses/{id}/chapters")
    public String addChapter(@PathVariable Long id, @RequestParam String title, RedirectAttributes ra) {
        Course course = courseRepo.findById(id).orElseThrow();
        int nextPos = course.getChapters().size() + 1;
        chapterRepo.save(CourseChapter.builder().course(course).title(title.trim()).position(nextPos).build());
        ra.addFlashAttribute("successMessage", "Đã thêm chương \"" + title + "\".");
        return "redirect:/teacher/courses/" + id;
    }

    @PostMapping("/courses/{cid}/chapters/{chid}/delete")
    public String deleteChapter(@PathVariable Long cid, @PathVariable Long chid, RedirectAttributes ra) {
        chapterRepo.deleteById(chid);
        ra.addFlashAttribute("warningMessage", "Đã xóa chương.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{courseId}/chapters/{chapterId}/lessons")
    public String addLesson(@PathVariable Long courseId,
                            @PathVariable Long chapterId,
                            @RequestParam String title,
                            @RequestParam(required = false) String content,
                            @RequestParam(defaultValue = "YOUTUBE") String videoType,
                            @RequestParam(required = false) String videoUrl,
                            @RequestParam(required = false) MultipartFile videoFile,
                            @RequestParam(defaultValue = "600") int durationSeconds,
                            @RequestParam(defaultValue = "false") boolean preventSkip,
                            RedirectAttributes ra) {
        Course course = courseRepo.findById(courseId).orElseThrow();
        CourseChapter chapter = chapterRepo.findById(chapterId).orElseThrow();
        int nextPos = chapter.getLessons().size() + 1;

        String finalUrl = videoUrl;
        CourseLesson.VideoType typeEnum = CourseLesson.VideoType.valueOf(videoType);
        if (videoFile != null && !videoFile.isEmpty()) {
            finalUrl = fileStorageService.store(videoFile, "videos");
            typeEnum = CourseLesson.VideoType.UPLOAD;
        }

        lessonRepo.save(CourseLesson.builder()
                .course(course)
                .chapter(chapter)
                .title(title.trim())
                .content(content)
                .videoType(typeEnum)
                .videoUrl(finalUrl)
                .durationSeconds(durationSeconds)
                .preventSkip(preventSkip)
                .position(nextPos)
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm bài giảng mới.");
        return "redirect:/teacher/courses/" + courseId;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/delete")
    public String deleteLesson(@PathVariable Long cid, @PathVariable Long lid, RedirectAttributes ra) {
        lessonRepo.deleteById(lid);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài giảng.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{courseId}/lessons/{lessonId}/interactions")
    public String addInteraction(@PathVariable Long courseId,
                                 @PathVariable Long lessonId,
                                 @RequestParam int timestampSeconds,
                                 @RequestParam String question,
                                 @RequestParam String optionsText,
                                 @RequestParam String correctAnswer,
                                 @RequestParam(required = false) String explanation,
                                 RedirectAttributes ra) {
        CourseLesson lesson = lessonRepo.findById(lessonId).orElseThrow();
        interactionRepo.save(VideoInteraction.builder()
                .lesson(lesson)
                .timestampSeconds(timestampSeconds)
                .question(question.trim())
                .optionsText(optionsText.trim())
                .correctAnswer(correctAnswer.trim())
                .explanation(explanation)
                .build());
        ra.addFlashAttribute("successMessage", "Đã gắn câu hỏi tương tác tại giây thứ " + timestampSeconds + ".");
        return "redirect:/teacher/courses/" + courseId;
    }

    @PostMapping("/courses/{cid}/interactions/{iid}/delete")
    public String deleteInteraction(@PathVariable Long cid, @PathVariable Long iid, RedirectAttributes ra) {
        interactionRepo.deleteById(iid);
        ra.addFlashAttribute("infoMessage", "Đã xóa câu hỏi tương tác.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-exam")
    public String attachExamToLesson(@PathVariable Long cid, @PathVariable Long lid,
                                     @RequestParam Long examId, RedirectAttributes ra) {
        CourseLesson lesson = lessonRepo.findById(lid).orElseThrow();
        Exam exam = examRepo.findById(examId).orElseThrow();
        exam.setCourse(lesson.getCourse());
        exam.setLesson(lesson);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã gắn đề \"" + exam.getTitle() + "\" vào bài giảng.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-doc")
    public String attachDocToLesson(@PathVariable Long cid, @PathVariable Long lid,
                                    @RequestParam Long docId, RedirectAttributes ra) {
        CourseLesson lesson = lessonRepo.findById(lid).orElseThrow();
        Document doc = docRepo.findById(docId).orElseThrow();
        doc.setCourse(lesson.getCourse());
        doc.setLesson(lesson);
        docRepo.save(doc);
        ra.addFlashAttribute("successMessage", "Đã đính kèm tài liệu \"" + doc.getTitle() + "\".");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/discussions/{did}/pin")
    public String togglePinDiscussion(@PathVariable Long cid, @PathVariable Long did) {
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        d.setPinned(!d.isPinned());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/discussions/{did}/resolve")
    public String toggleResolveDiscussion(@PathVariable Long cid, @PathVariable Long did) {
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        d.setResolved(!d.isResolved());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{id}/delete")
    public String deleteCourse(@PathVariable Long id, RedirectAttributes ra) {
        courseRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa khóa học.");
        return "redirect:/teacher/courses";
    }

    // ==================== 4. ĐỀ THI: xem TeacherExamController ====================

    // ==================== 5. BÀI TẬP VỀ NHÀ (NỘP FILE & PHIẾU TRẮC NGHIỆM TỰ CHẤM) ====================

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Homework> list = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        long totalSubs = list.stream().mapToLong(h -> h.getSubmissions().size()).sum();
        long gradedSubs = list.stream().flatMap(h -> h.getSubmissions().stream()).filter(s -> s.getScore() != null).count();

        model.addAttribute("homeworks", list);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("totalSubs", totalSubs);
        model.addAttribute("gradedSubs", gradedSubs);
        model.addAttribute("ungradedSubs", totalSubs - gradedSubs);
        return "teacher/homeworks";
    }

    @PostMapping("/homeworks")
    public String createHomework(@RequestParam String title,
                                 @RequestParam(required = false) String description,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(required = false) String deadline,
                                 @RequestParam(defaultValue = "file") String submissionMode,
                                 @RequestParam(required = false) String answerKey,
                                 @RequestParam(defaultValue = "true") boolean showAnswerToStudents,
                                 @RequestParam(required = false) MultipartFile attachmentFile,
                                 HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        LocalDateTime dl = (deadline != null && !deadline.isBlank()) ? LocalDateTime.parse(deadline) : LocalDateTime.now().plusDays(7);
        String attachUrl = fileStorageService.store(attachmentFile, "homeworks");

        String cleanKey = null;
        Integer qCount = null;
        if ("answers".equalsIgnoreCase(submissionMode) && answerKey != null && !answerKey.isBlank()) {
            String[] parts = Arrays.stream(answerKey.toUpperCase().split("[,;\\s]+"))
                    .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
            cleanKey = String.join(",", parts);
            qCount = parts.length;
        }

        homeworkRepo.save(Homework.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .description(description)
                .submissionMode(submissionMode)
                .questionCount(qCount)
                .answerKey(cleanKey)
                .showAnswerToStudents(showAnswerToStudents)
                .attachmentUrl(attachUrl)
                .deadline(dl)
                .build());
        ra.addFlashAttribute("successMessage", "Đã giao bài tập mới.");
        return "redirect:/teacher/homeworks";
    }

    @GetMapping("/homeworks/{id}")
    @Transactional(readOnly = true)
    public String homeworkDetail(@PathVariable Long id, Model model) {
        Homework hw = homeworkRepo.findById(id).orElseThrow();
        List<HomeworkSubmission> submissions = submissionRepo.findByHomeworkOrderBySubmitTimeDesc(hw);
        model.addAttribute("homework", hw);
        model.addAttribute("submissions", submissions);
        return "teacher/homework-detail";
    }

    @PostMapping("/submissions/{subId}/grade")
    public String gradeSubmission(@PathVariable Long subId,
                                  @RequestParam Double score,
                                  @RequestParam(required = false) String feedback,
                                  RedirectAttributes ra) {
        HomeworkSubmission sub = submissionRepo.findById(subId).orElseThrow();
        sub.setScore(score);
        sub.setTeacherFeedback(feedback);
        submissionRepo.save(sub);
        ra.addFlashAttribute("successMessage", "Đã lưu điểm cho học sinh " + sub.getStudent().getFullName() + ".");
        return "redirect:/teacher/homeworks/" + sub.getHomework().getId();
    }

    @PostMapping("/homeworks/{id}/delete")
    public String deleteHomework(@PathVariable Long id, RedirectAttributes ra) {
        homeworkRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài tập.");
        return "redirect:/teacher/homeworks";
    }

    // ==================== 6. KHO HỌC LIỆU & THƯ MỤC ====================

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("documents", docRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("folders", folderRepo.findByTeacherOrderByNameAsc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/documents";
    }

    @PostMapping("/folders")
    public String createFolder(@RequestParam String name, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        folderRepo.save(Folder.builder().teacher(teacher).name(name.trim()).build());
        ra.addFlashAttribute("successMessage", "Đã tạo thư mục \"" + name + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents")
    public String uploadDocument(@RequestParam String title,
                                 @RequestParam(required = false) MultipartFile file,
                                 @RequestParam(required = false) String externalUrl,
                                 @RequestParam(required = false) Long folderId,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(defaultValue = "true") boolean isPublic,
                                 HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        String url = fileStorageService.store(file, "documents");
        String fileType = "PDF";
        long fileSize = 0L;

        if (url != null && file != null) {
            fileType = fileStorageService.detectFileType(file.getOriginalFilename());
            fileSize = file.getSize();
        } else if (externalUrl != null && !externalUrl.isBlank()) {
            url = externalUrl.trim();
            fileType = fileStorageService.detectFileType(url);
        } else {
            ra.addFlashAttribute("errorMessage", "Vui lòng chọn tệp tải lên hoặc nhập đường dẫn tài liệu.");
            return "redirect:/teacher/documents";
        }

        Folder folder = folderId != null ? folderRepo.findById(folderId).orElse(null) : null;
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;

        docRepo.save(Document.builder()
                .teacher(teacher)
                .folder(folder)
                .schoolClass(cls)
                .title(title.trim())
                .fileUrl(url)
                .fileType(fileType)
                .fileSize(fileSize)
                .isPublic(isPublic)
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm tài liệu \"" + title + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents/{id}/delete")
    public String deleteDocument(@PathVariable Long id, RedirectAttributes ra) {
        docRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa tài liệu.");
        return "redirect:/teacher/documents";
    }
}
