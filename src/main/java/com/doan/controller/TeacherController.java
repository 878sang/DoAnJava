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
import java.time.format.DateTimeParseException;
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

    private Course ownedCourse(Long courseId, HttpSession session) {
        Course course = courseRepo.findById(courseId).orElseThrow();
        User teacher = currentUser(session);
        if (teacher.getRole() != User.Role.ADMIN && !course.getTeacher().getId().equals(teacher.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý khóa học này.");
        }
        return course;
    }

    private CourseLesson ownedLesson(Long lessonId, Long courseId, HttpSession session) {
        Course course = ownedCourse(courseId, session);
        CourseLesson lesson = lessonRepo.findById(lessonId).orElseThrow();
        if (!lesson.getCourse().getId().equals(course.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Bài học không thuộc khóa học này.");
        }
        return lesson;
    }

    private boolean canManageClass(User user, SchoolClass cls) {
        return user.getRole() == User.Role.ADMIN
                || (cls.getTeacher() != null && cls.getTeacher().getId().equals(user.getId()));
    }

    private boolean canManageHomework(User user, Homework hw) {
        return user.getRole() == User.Role.ADMIN
                || (hw.getTeacher() != null && hw.getTeacher().getId().equals(user.getId()));
    }

    private String generateUniqueJoinCode() {
        String code;
        do {
            code = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        } while (classRepo.findByJoinCode(code).isPresent());
        return code;
    }

    private String validateClassFields(String className, String academicYear) {
        if (className == null || className.trim().isEmpty()) {
            return "Tên lớp học không được để trống.";
        }
        String cleanName = className.trim();
        if (cleanName.length() < 2 || cleanName.length() > 80) {
            return "Tên lớp học phải từ 2 đến 80 ký tự.";
        }
        if (academicYear != null && academicYear.trim().length() > 30) {
            return "Niên khóa không được vượt quá 30 ký tự.";
        }
        return null;
    }

    // ==================== 0. ALIAS REDIRECTS (TƯƠNG THÍCH MENU DB CŨ) ====================

    @GetMapping("/homework")
    public String legacyHomework() {
        return "redirect:/teacher/homeworks";
    }

    @GetMapping("/students")
    public String legacyStudents() {
        return "redirect:/teacher/classes";
    }

    @GetMapping("/contact")
    public String legacyContact() {
        return "redirect:/contact";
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
    public String createClass(@RequestParam(required = false) String className,
                              @RequestParam(required = false) String academicYear,
                              HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        String error = validateClassFields(className, academicYear);
        if (error != null) {
            ra.addFlashAttribute("errorMessage", error);
            return "redirect:/teacher/classes";
        }
        String cleanName = className.trim();
        String cleanYear = (academicYear != null && !academicYear.isBlank()) ? academicYear.trim() : "2026 - 2027";
        String code = generateUniqueJoinCode();
        classRepo.save(SchoolClass.builder()
                .teacher(teacher)
                .className(cleanName)
                .academicYear(cleanYear)
                .joinCode(code)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo lớp học \"" + cleanName + "\" (Mã tham gia: " + code + ").");
        return "redirect:/teacher/classes";
    }

    @GetMapping("/classes/{id}")
    @Transactional(readOnly = true)
    public String classDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xem hoặc quản lý lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        model.addAttribute("schoolClass", cls);
        model.addAttribute("classExams", examRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        model.addAttribute("classHomeworks", homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        return "teacher/class-detail";
    }

    @PostMapping("/classes/{id}/update")
    public String updateClass(@PathVariable Long id,
                              @RequestParam(required = false) String className,
                              @RequestParam(required = false) String academicYear,
                              HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền chỉnh sửa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        String error = validateClassFields(className, academicYear);
        if (error != null) {
            ra.addFlashAttribute("errorMessage", error);
            return "redirect:/teacher/classes/" + id;
        }
        cls.setClassName(className.trim());
        cls.setAcademicYear(academicYear != null && !academicYear.isBlank() ? academicYear.trim() : null);
        classRepo.save(cls);
        ra.addFlashAttribute("successMessage", "Đã cập nhật thông tin lớp học \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/students/{studentId}/remove")
    @Transactional
    public String removeStudentFromClass(@PathVariable Long id, @PathVariable Long studentId,
                                         HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền quản lý học sinh của lớp học này.");
            return "redirect:/teacher/classes";
        }
        boolean removed = cls.getStudents().removeIf(s -> s.getId().equals(studentId));
        if (!removed) {
            ra.addFlashAttribute("warningMessage", "Học sinh này không có trong danh sách lớp.");
            return "redirect:/teacher/classes/" + id;
        }
        classRepo.save(cls);
        ra.addFlashAttribute("warningMessage", "Đã gỡ học sinh khỏi lớp \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/toggle-lock")
    public String toggleLock(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền khóa hoặc mở khóa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        cls.setLocked(!cls.isLocked());
        classRepo.save(cls);
        ra.addFlashAttribute("infoMessage", cls.isLocked()
                ? "Đã khóa lớp học \"" + cls.getClassName() + "\"."
                : "Đã mở khóa lớp học \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes";
    }

    @PostMapping("/classes/{id}/delete")
    @Transactional
    public String deleteClass(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        String className = cls.getClassName();
        int studentCount = cls.getStudents().size();
        List<Homework> linkedHomeworks = homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Homework hw : linkedHomeworks) {
            hw.setSchoolClass(null);
        }
        homeworkRepo.saveAll(linkedHomeworks);

        List<Exam> linkedExams = examRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Exam exam : linkedExams) {
            exam.setSchoolClass(null);
        }
        examRepo.saveAll(linkedExams);

        List<Course> linkedCourses = courseRepo.findBySchoolClass(cls);
        for (Course course : linkedCourses) {
            course.setSchoolClass(null);
        }
        courseRepo.saveAll(linkedCourses);

        List<Document> linkedDocs = docRepo.findBySchoolClass(cls);
        for (Document doc : linkedDocs) {
            doc.setSchoolClass(null);
        }
        docRepo.saveAll(linkedDocs);

        List<Folder> linkedFolders = folderRepo.findBySchoolClass(cls);
        for (Folder folder : linkedFolders) {
            folder.setSchoolClass(null);
        }
        folderRepo.saveAll(linkedFolders);

        cls.getStudents().clear();
        classRepo.saveAndFlush(cls);
        classRepo.delete(cls);

        if (studentCount > 0 || !linkedHomeworks.isEmpty()) {
            ra.addFlashAttribute("warningMessage",
                    "Đã xóa lớp học \"" + className + "\" (đã gỡ " + studentCount
                            + " học sinh khỏi lớp và giữ lại " + linkedHomeworks.size()
                            + " bài tập ở chế độ chung).");
        } else {
            ra.addFlashAttribute("warningMessage", "Đã xóa lớp học \"" + className + "\".");
        }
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
        Course course = ownedCourse(id, session);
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
                               HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(id, session);
        course.setTitle(title.trim());
        course.setSubjectName(subjectName);
        course.setDescription(description);
        course.setStatus(Course.Status.valueOf(status));
        courseRepo.save(course);
        ra.addFlashAttribute("successMessage", "Đã cập nhật khóa học.");
        return "redirect:/teacher/courses/" + id;
    }

    @PostMapping("/courses/{id}/chapters")
    public String addChapter(@PathVariable Long id, @RequestParam String title,
                             HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(id, session);
        int nextPos = course.getChapters().size() + 1;
        chapterRepo.save(CourseChapter.builder().course(course).title(title.trim()).position(nextPos).build());
        ra.addFlashAttribute("successMessage", "Đã thêm chương \"" + title + "\".");
        return "redirect:/teacher/courses/" + id;
    }

    @PostMapping("/courses/{cid}/chapters/{chid}/delete")
    public String deleteChapter(@PathVariable Long cid, @PathVariable Long chid,
                                HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        CourseChapter chapter = chapterRepo.findById(chid).orElseThrow();
        if (!chapter.getCourse().getId().equals(cid)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Chương không thuộc khóa học này.");
        chapterRepo.delete(chapter);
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
                            HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(courseId, session);
        CourseChapter chapter = chapterRepo.findById(chapterId).orElseThrow();
        if (!chapter.getCourse().getId().equals(courseId)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Chương không thuộc khóa học này.");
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
    public String deleteLesson(@PathVariable Long cid, @PathVariable Long lid,
                               HttpSession session, RedirectAttributes ra) {
        ownedLesson(lid, cid, session);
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
                                 HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lessonId, courseId, session);
        if (timestampSeconds < 0 || timestampSeconds > lesson.getDurationSeconds()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Mốc thời gian không hợp lệ.");
        }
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
    public String deleteInteraction(@PathVariable Long cid, @PathVariable Long iid,
                                    HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        VideoInteraction interaction = interactionRepo.findById(iid).orElseThrow();
        if (!interaction.getLesson().getCourse().getId().equals(cid)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc khóa học này.");
        interactionRepo.delete(interaction);
        ra.addFlashAttribute("infoMessage", "Đã xóa câu hỏi tương tác.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-exam")
    public String attachExamToLesson(@PathVariable Long cid, @PathVariable Long lid,
                                     @RequestParam Long examId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Exam exam = examRepo.findById(examId).orElseThrow();
        if (!exam.getTeacher().getId().equals(currentUser(session).getId())) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền gắn đề thi này.");
        exam.setCourse(lesson.getCourse());
        exam.setLesson(lesson);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã gắn đề \"" + exam.getTitle() + "\" vào bài giảng.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-doc")
    public String attachDocToLesson(@PathVariable Long cid, @PathVariable Long lid,
                                    @RequestParam Long docId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Document doc = docRepo.findById(docId).orElseThrow();
        if (!doc.getTeacher().getId().equals(currentUser(session).getId())) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền gắn tài liệu này.");
        doc.setCourse(lesson.getCourse());
        doc.setLesson(lesson);
        docRepo.save(doc);
        ra.addFlashAttribute("successMessage", "Đã đính kèm tài liệu \"" + doc.getTitle() + "\".");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/discussions/{did}/pin")
    public String togglePinDiscussion(@PathVariable Long cid, @PathVariable Long did, HttpSession session) {
        ownedCourse(cid, session);
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        if (!d.getCourse().getId().equals(cid)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        d.setPinned(!d.isPinned());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/discussions/{did}/resolve")
    public String toggleResolveDiscussion(@PathVariable Long cid, @PathVariable Long did, HttpSession session) {
        ownedCourse(cid, session);
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        if (!d.getCourse().getId().equals(cid)) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        d.setResolved(!d.isResolved());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{id}/delete")
    public String deleteCourse(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        ownedCourse(id, session);
        courseRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa khóa học.");
        return "redirect:/teacher/courses";
    }

    // ==================== 4. QUẢN LÝ ĐỀ THI, IMPORT TEXT & NHÂN BẢN ====================

    @GetMapping("/exams")
    @Transactional(readOnly = true)
    public String exams(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("exams", examRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/exams";
    }

    @PostMapping("/exams")
    public String createExam(@RequestParam String title,
                             @RequestParam(defaultValue = "EXAM") String type,
                             @RequestParam(defaultValue = "30") int duration,
                             @RequestParam(defaultValue = "1") int maxAttempts,
                             @RequestParam(required = false) Long classId,
                             @RequestParam(defaultValue = "false") boolean strict,
                             @RequestParam(defaultValue = "true") boolean showResults,
                             @RequestParam(defaultValue = "false") boolean shuffleQuestions,
                             @RequestParam(defaultValue = "false") boolean shuffleAnswers,
                             HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        Exam exam = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .type(Exam.ExamType.valueOf(type))
                .duration(duration)
                .maxAttempts(maxAttempts)
                .strict(strict)
                .showResults(showResults)
                .shuffleQuestions(shuffleQuestions)
                .shuffleAnswers(shuffleAnswers)
                .status(Exam.Status.PUBLISHED)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo đề mới. Bạn có thể thêm từng câu hoặc dán nhanh từ Word.");
        return "redirect:/teacher/exams/" + exam.getId();
    }

    @PostMapping("/exams/{id}/duplicate")
    @Transactional
    public String duplicateExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Exam src = examRepo.findById(id).orElseThrow();
        Exam copy = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(src.getSchoolClass())
                .course(src.getCourse())
                .title(src.getTitle() + " (Bản sao)")
                .type(src.getType())
                .duration(src.getDuration())
                .maxAttempts(src.getMaxAttempts())
                .strict(src.isStrict())
                .showResults(src.isShowResults())
                .shuffleQuestions(src.isShuffleQuestions())
                .shuffleAnswers(src.isShuffleAnswers())
                .status(Exam.Status.DRAFT)
                .build());

        for (Question q : src.getQuestions()) {
            Question newQ = questionRepo.save(Question.builder()
                    .exam(copy)
                    .content(q.getContent())
                    .explanation(q.getExplanation())
                    .score(q.getScore())
                    .questionType(q.getQuestionType())
                    .build());
            for (QuestionOption opt : q.getOptions()) {
                optionRepo.save(QuestionOption.builder()
                        .question(newQ)
                        .content(opt.getContent())
                        .correct(opt.isCorrect())
                        .build());
            }
        }
        ra.addFlashAttribute("successMessage", "Đã nhân bản đề thi thành công.");
        return "redirect:/teacher/exams/" + copy.getId();
    }

    @GetMapping("/exams/{id}")
    @Transactional(readOnly = true)
    public String examDetail(@PathVariable Long id, Model model) {
        Exam exam = examRepo.findById(id).orElseThrow();
        List<ExamAttempt> attempts = attemptRepo.findByExamOrderByStartTimeDesc(exam);
        model.addAttribute("exam", exam);
        model.addAttribute("attempts", attempts);
        return "teacher/exam-detail";
    }

    @PostMapping("/exams/{id}/update")
    public String updateExam(@PathVariable Long id,
                             @RequestParam String title,
                             @RequestParam int duration,
                             @RequestParam int maxAttempts,
                             @RequestParam String status,
                             @RequestParam(defaultValue = "false") boolean strict,
                             @RequestParam(defaultValue = "false") boolean showResults,
                             @RequestParam(defaultValue = "false") boolean shuffleQuestions,
                             @RequestParam(defaultValue = "false") boolean shuffleAnswers,
                             RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        exam.setTitle(title.trim());
        exam.setDuration(duration);
        exam.setMaxAttempts(maxAttempts);
        exam.setStatus(Exam.Status.valueOf(status));
        exam.setStrict(strict);
        exam.setShowResults(showResults);
        exam.setShuffleQuestions(shuffleQuestions);
        exam.setShuffleAnswers(shuffleAnswers);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã lưu cấu hình đề thi.");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{id}/import-text")
    @Transactional
    public String importQuestionsFromText(@PathVariable Long id,
                                          @RequestParam String rawText,
                                          @RequestParam(defaultValue = "1.0") double scorePerQuestion,
                                          RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        List<Question> parsed = examTextImportService.parseQuestions(rawText, exam, scorePerQuestion);
        if (parsed.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Không nhận diện được câu hỏi nào. Hãy kiểm tra lại định dạng văn bản.");
            return "redirect:/teacher/exams/" + id;
        }
        questionRepo.saveAll(parsed);
        ra.addFlashAttribute("successMessage", "Đã nhập tự động " + parsed.size() + " câu hỏi từ văn bản!");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{id}/questions")
    @Transactional
    public String addQuestion(@PathVariable Long id,
                              @RequestParam String content,
                              @RequestParam(defaultValue = "SINGLE_CHOICE") String questionType,
                              @RequestParam(defaultValue = "1.0") double score,
                              @RequestParam(required = false) String explanation,
                              @RequestParam(required = false) List<String> optionContents,
                              @RequestParam(required = false) List<Integer> correctIndices,
                              RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        Question q = questionRepo.save(Question.builder()
                .exam(exam)
                .content(content.trim())
                .questionType(Question.QuestionType.valueOf(questionType))
                .score(score)
                .explanation(explanation)
                .build());

        if (optionContents != null) {
            for (int i = 0; i < optionContents.size(); i++) {
                String optText = optionContents.get(i);
                if (optText != null && !optText.isBlank()) {
                    boolean isCorr = correctIndices != null && correctIndices.contains(i);
                    optionRepo.save(QuestionOption.builder()
                            .question(q)
                            .content(optText.trim())
                            .correct(isCorr)
                            .build());
                }
            }
        }
        ra.addFlashAttribute("successMessage", "Đã thêm câu hỏi vào đề thi.");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{examId}/questions/{qId}/delete")
    public String deleteQuestion(@PathVariable Long examId, @PathVariable Long qId, RedirectAttributes ra) {
        questionRepo.deleteById(qId);
        ra.addFlashAttribute("warningMessage", "Đã xóa câu hỏi.");
        return "redirect:/teacher/exams/" + examId;
    }

    @PostMapping("/exams/{id}/delete")
    public String deleteExam(@PathVariable Long id, RedirectAttributes ra) {
        examRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa đề thi.");
        return "redirect:/teacher/exams";
    }

    // ==================== 5. BÀI TẬP VỀ NHÀ (NỘP FILE & PHIẾU TRẮC NGHIỆM TỰ CHẤM) ====================

    private String normalizeAndValidateAnswerKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String[] parts = Arrays.stream(rawKey.toUpperCase().split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        if (parts.length == 0 || parts.length > 100) {
            return null;
        }
        for (String p : parts) {
            if (!Set.of("A", "B", "C", "D").contains(p)) {
                return null;
            }
        }
        return String.join(",", parts);
    }

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(@RequestParam(required = false) Long classId,
                            HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Homework> list = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        if (classId != null) {
            if (classId == 0L) {
                list = list.stream().filter(h -> h.getSchoolClass() == null).toList();
            } else {
                list = list.stream()
                        .filter(h -> h.getSchoolClass() != null && h.getSchoolClass().getId().equals(classId))
                        .toList();
            }
        }
        long totalSubs = list.stream().mapToLong(h -> h.getSubmissions().size()).sum();
        long gradedSubs = list.stream().flatMap(h -> h.getSubmissions().stream()).filter(s -> s.getScore() != null).count();

        model.addAttribute("homeworks", list);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("selectedClassId", classId);
        model.addAttribute("totalSubs", totalSubs);
        model.addAttribute("gradedSubs", gradedSubs);
        model.addAttribute("ungradedSubs", totalSubs - gradedSubs);
        return "teacher/homeworks";
    }

    @PostMapping("/homeworks")
    public String createHomework(@RequestParam(required = false) String title,
                                 @RequestParam(required = false) String description,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(required = false) String deadline,
                                 @RequestParam(defaultValue = "file") String submissionMode,
                                 @RequestParam(required = false) String answerKey,
                                 @RequestParam(defaultValue = "false") boolean showAnswerToStudents,
                                 @RequestParam(required = false) MultipartFile attachmentFile,
                                 HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        if (title == null || title.trim().isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được để trống.");
            return "redirect:/teacher/homeworks";
        }
        String cleanTitle = title.trim();
        if (cleanTitle.length() > 255) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được vượt quá 255 ký tự.");
            return "redirect:/teacher/homeworks";
        }
        String mode = submissionMode != null ? submissionMode.trim().toLowerCase() : "file";
        if (!"file".equals(mode) && !"answers".equals(mode)) {
            ra.addFlashAttribute("errorMessage", "Hình thức nộp bài không hợp lệ.");
            return "redirect:/teacher/homeworks";
        }

        SchoolClass cls = null;
        if (classId != null) {
            cls = classRepo.findById(classId).orElse(null);
            if (cls == null || !canManageClass(teacher, cls)) {
                ra.addFlashAttribute("errorMessage", "Bạn chỉ được giao bài tập cho lớp học thuộc quyền phụ trách của mình.");
                return "redirect:/teacher/homeworks";
            }
        }

        LocalDateTime dl;
        if (deadline != null && !deadline.isBlank()) {
            try {
                dl = LocalDateTime.parse(deadline.trim());
            } catch (DateTimeParseException ex) {
                ra.addFlashAttribute("errorMessage", "Định dạng hạn nộp không hợp lệ.");
                return "redirect:/teacher/homeworks";
            }
        } else {
            dl = LocalDateTime.now().plusDays(7);
        }

        String cleanKey = null;
        Integer qCount = null;
        if ("answers".equals(mode)) {
            cleanKey = normalizeAndValidateAnswerKey(answerKey);
            if (cleanKey == null) {
                ra.addFlashAttribute("errorMessage", "Đáp án chuẩn không hợp lệ. Vui lòng nhập từ 1 đến 100 đáp án A, B, C hoặc D cách nhau bởi dấu phẩy (VD: A,B,C,D,A).");
                return "redirect:/teacher/homeworks";
            }
            qCount = cleanKey.split(",").length;
        }

        String attachUrl = fileStorageService.store(attachmentFile, "homeworks");

        homeworkRepo.save(Homework.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(cleanTitle)
                .description(description != null ? description.trim() : null)
                .submissionMode(mode)
                .questionCount(qCount)
                .answerKey(cleanKey)
                .showAnswerToStudents(showAnswerToStudents)
                .attachmentUrl(attachUrl)
                .deadline(dl)
                .build());
        ra.addFlashAttribute("successMessage", "Đã giao bài tập mới \"" + cleanTitle + "\".");
        return "redirect:/teacher/homeworks";
    }

    @GetMapping("/homeworks/{id}")
    @Transactional(readOnly = true)
    public String homeworkDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xem hoặc quản lý bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        List<HomeworkSubmission> submissions = submissionRepo.findByHomeworkOrderBySubmitTimeDesc(hw);
        model.addAttribute("homework", hw);
        model.addAttribute("submissions", submissions);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/homework-detail";
    }

    @PostMapping("/homeworks/{id}/update")
    @Transactional
    public String updateHomework(@PathVariable Long id,
                                 @RequestParam(required = false) String title,
                                 @RequestParam(required = false) String description,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(required = false) String deadline,
                                 @RequestParam(required = false) String submissionMode,
                                 @RequestParam(required = false) String answerKey,
                                 @RequestParam(defaultValue = "false") boolean showAnswerToStudents,
                                 @RequestParam(required = false) MultipartFile attachmentFile,
                                 HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền chỉnh sửa bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        if (title == null || title.trim().isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được để trống.");
            return "redirect:/teacher/homeworks/" + id;
        }
        String cleanTitle = title.trim();
        if (cleanTitle.length() > 255) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được vượt quá 255 ký tự.");
            return "redirect:/teacher/homeworks/" + id;
        }

        SchoolClass cls = null;
        if (classId != null) {
            cls = classRepo.findById(classId).orElse(null);
            if (cls == null || !canManageClass(teacher, cls)) {
                ra.addFlashAttribute("errorMessage", "Bạn chỉ được gán bài tập cho lớp học thuộc quyền phụ trách của mình.");
                return "redirect:/teacher/homeworks/" + id;
            }
        }

        if (deadline != null && !deadline.isBlank()) {
            try {
                hw.setDeadline(LocalDateTime.parse(deadline.trim()));
            } catch (DateTimeParseException ex) {
                ra.addFlashAttribute("errorMessage", "Định dạng hạn nộp không hợp lệ.");
                return "redirect:/teacher/homeworks/" + id;
            }
        }

        boolean hasSubmissions = submissionRepo.countByHomework(hw) > 0;
        if (hasSubmissions) {
            if (submissionMode != null && !submissionMode.trim().equalsIgnoreCase(hw.getSubmissionMode())) {
                ra.addFlashAttribute("errorMessage", "Bài tập đã có học sinh nộp bài nên không thể thay đổi hình thức nộp để bảo toàn kết quả.");
                return "redirect:/teacher/homeworks/" + id;
            }
            if ("answers".equalsIgnoreCase(hw.getSubmissionMode()) && answerKey != null && !answerKey.isBlank()) {
                String normalized = normalizeAndValidateAnswerKey(answerKey);
                if (normalized == null || !normalized.equalsIgnoreCase(hw.getAnswerKey())) {
                    ra.addFlashAttribute("errorMessage", "Bài tập đã có học sinh nộp bài nên không thể thay đổi đáp án chuẩn để tránh sai lệch điểm số.");
                    return "redirect:/teacher/homeworks/" + id;
                }
            }
        } else {
            String mode = (submissionMode != null && !submissionMode.isBlank())
                    ? submissionMode.trim().toLowerCase()
                    : hw.getSubmissionMode();
            if (!"file".equals(mode) && !"answers".equals(mode)) {
                ra.addFlashAttribute("errorMessage", "Hình thức nộp bài không hợp lệ.");
                return "redirect:/teacher/homeworks/" + id;
            }
            if ("answers".equals(mode)) {
                String cleanKey = normalizeAndValidateAnswerKey(answerKey);
                if (cleanKey == null) {
                    ra.addFlashAttribute("errorMessage", "Đáp án chuẩn không hợp lệ. Vui lòng nhập từ 1 đến 100 đáp án A, B, C hoặc D cách nhau bởi dấu phẩy.");
                    return "redirect:/teacher/homeworks/" + id;
                }
                hw.setSubmissionMode("answers");
                hw.setAnswerKey(cleanKey);
                hw.setQuestionCount(cleanKey.split(",").length);
            } else {
                hw.setSubmissionMode("file");
                hw.setAnswerKey(null);
                hw.setQuestionCount(null);
            }
        }

        String attachUrl = fileStorageService.store(attachmentFile, "homeworks");
        if (attachUrl != null) {
            hw.setAttachmentUrl(attachUrl);
        }

        hw.setTitle(cleanTitle);
        hw.setDescription(description != null ? description.trim() : null);
        hw.setSchoolClass(cls);
        hw.setShowAnswerToStudents(showAnswerToStudents);
        homeworkRepo.save(hw);

        ra.addFlashAttribute("successMessage", "Đã cập nhật bài tập \"" + hw.getTitle() + "\".");
        return "redirect:/teacher/homeworks/" + id;
    }

    @PostMapping("/submissions/{subId}/grade")
    @Transactional
    public String gradeSubmission(@PathVariable Long subId,
                                  @RequestParam(required = false) Double score,
                                  @RequestParam(required = false) String feedback,
                                  HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        HomeworkSubmission sub = submissionRepo.findById(subId).orElse(null);
        if (sub == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài nộp.");
            return "redirect:/teacher/homeworks";
        }
        Homework hw = sub.getHomework();
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền chấm điểm bài nộp thuộc bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        if (score == null || Double.isNaN(score) || Double.isInfinite(score) || score < 0.0 || score > 10.0) {
            ra.addFlashAttribute("errorMessage", "Điểm số không hợp lệ. Vui lòng nhập điểm từ 0 đến 10.");
            return "redirect:/teacher/homeworks/" + hw.getId();
        }
        double cleanScore = Math.round(score * 100.0) / 100.0;
        sub.setScore(cleanScore);
        sub.setTeacherFeedback(feedback != null ? feedback.trim() : null);
        submissionRepo.save(sub);
        ra.addFlashAttribute("successMessage", "Đã lưu điểm " + cleanScore + "/10 cho học sinh " + sub.getStudent().getFullName() + ".");
        return "redirect:/teacher/homeworks/" + hw.getId();
    }

    @PostMapping("/homeworks/{id}/delete")
    @Transactional
    public String deleteHomework(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        long subCount = submissionRepo.countByHomework(hw);
        if (subCount > 0) {
            ra.addFlashAttribute("warningMessage",
                    "Không thể xóa bài tập \"" + hw.getTitle() + "\" vì đã có " + subCount
                            + " bài nộp của học sinh. Vui lòng giữ lại hoặc chỉnh sửa để bảo toàn kết quả.");
            return "redirect:/teacher/homeworks";
        }
        String title = hw.getTitle();
        homeworkRepo.delete(hw);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài tập \"" + title + "\".");
        return "redirect:/teacher/homeworks";
    }

    // ==================== 6. KHO HỌC LIỆU & THƯ MỤC ====================

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(@RequestParam(required = false) String q,
                            @RequestParam(required = false) Long folderId,
                            HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Document> docs = docRepo.findByTeacherOrderByCreatedAtDesc(teacher);

        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            docs = docs.stream().filter(d -> d.getTitle().toLowerCase().contains(kw)).toList();
        }
        if (folderId != null) {
            docs = docs.stream()
                    .filter(d -> d.getFolder() != null && d.getFolder().getId().equals(folderId))
                    .toList();
        }

        model.addAttribute("documents", docs);
        model.addAttribute("folders", folderRepo.findByTeacherOrderByNameAsc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("q", q);
        model.addAttribute("selectedFolderId", folderId);
        return "teacher/documents";
    }

    private boolean canManage(Document doc, User user) {
        return user.getRole() == User.Role.ADMIN || doc.getTeacher().getId().equals(user.getId());
    }

    @PostMapping("/folders")
    public String createFolder(@RequestParam String name, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        folderRepo.save(Folder.builder().teacher(teacher).name(name.trim()).build());
        ra.addFlashAttribute("successMessage", "Đã tạo thư mục \"" + name + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/folders/{id}/rename")
    public String renameFolder(@PathVariable Long id, @RequestParam String name,
                               HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Folder folder = folderRepo.findById(id).orElse(null);
        if (folder == null || !folder.getTeacher().getId().equals(teacher.getId()) || name.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Không thể đổi tên thư mục.");
            return "redirect:/teacher/documents";
        }
        folder.setName(name.trim());
        folderRepo.save(folder);
        ra.addFlashAttribute("successMessage", "Đã đổi tên thư mục.");
        return "redirect:/teacher/documents?folderId=" + id;
    }

    @PostMapping("/folders/{id}/delete")
    @Transactional
    public String deleteFolder(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Folder folder = folderRepo.findById(id).orElse(null);
        if (folder == null || !folder.getTeacher().getId().equals(teacher.getId())) {
            ra.addFlashAttribute("errorMessage", "Không thể xóa thư mục này.");
            return "redirect:/teacher/documents";
        }
        List<Document> inside = docRepo.findByFolder(folder);
        inside.forEach(d -> d.setFolder(null));   // giữ lại tài liệu, chỉ bỏ khỏi thư mục
        docRepo.saveAll(inside);
        folderRepo.delete(folder);
        ra.addFlashAttribute("warningMessage", "Đã xóa thư mục (tài liệu bên trong được giữ lại).");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents")
    public String uploadDocument(@RequestParam String title,
                                 @RequestParam(required = false) MultipartFile file,
                                 @RequestParam(required = false) String externalUrl,
                                 @RequestParam(required = false) Long folderId,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(defaultValue = "false") boolean isPublic,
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

    @PostMapping("/documents/{id}/update")
    public String updateDocument(@PathVariable Long id,
                                 @RequestParam String title,
                                 @RequestParam(required = false) Long folderId,
                                 @RequestParam(required = false) Long classId,
                                 @RequestParam(defaultValue = "false") boolean isPublic,
                                 HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Document doc = docRepo.findById(id).orElse(null);
        if (doc == null || !canManage(doc, teacher)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền sửa tài liệu này.");
            return "redirect:/teacher/documents";
        }
        doc.setTitle(title.trim());
        doc.setFolder(folderId != null ? folderRepo.findById(folderId).orElse(null) : null);
        doc.setSchoolClass(classId != null ? classRepo.findById(classId).orElse(null) : null);
        doc.setPublic(isPublic);
        docRepo.save(doc);
        ra.addFlashAttribute("successMessage", "Đã cập nhật tài liệu \"" + doc.getTitle() + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents/{id}/delete")
    public String deleteDocument(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Document doc = docRepo.findById(id).orElse(null);
        if (doc == null || !canManage(doc, teacher)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa tài liệu này.");
            return "redirect:/teacher/documents";
        }
        fileStorageService.delete(doc.getFileUrl());
        docRepo.delete(doc);
        ra.addFlashAttribute("warningMessage", "Đã xóa tài liệu.");
        return "redirect:/teacher/documents";
    }
}
