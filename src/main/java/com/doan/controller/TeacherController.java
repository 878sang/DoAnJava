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
