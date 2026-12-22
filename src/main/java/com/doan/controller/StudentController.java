package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.FileStorageService;
import jakarta.servlet.http.HttpServletRequest;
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
import java.util.stream.Collectors;

@Controller
@RequestMapping("/student")
@RequiredArgsConstructor
public class StudentController {

    private final UserRepository userRepo;
    private final CourseRepository courseRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final LessonProgressRepository progressRepo;
    private final VideoInteractionRepository interactionRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamRepository examRepo;
    private final ExamAttemptRepository attemptRepo;
    private final HomeworkRepository homeworkRepo;
    private final HomeworkSubmissionRepository submissionRepo;
    private final SchoolClassRepository classRepo;
    private final DocumentRepository docRepo;
    private final FileStorageService fileStorageService;

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }

    // ==================== 0. ALIAS REDIRECTS (TƯƠNG THÍCH MENU DB CŨ) ====================

    @GetMapping("/home")
    public String legacyHome() {
        return "redirect:/student/exams";
    }

    @GetMapping("/homework")
    public String legacyHomework() {
        return "redirect:/student/homeworks";
    }

    @GetMapping("/document-market")
    public String legacyDocumentMarket() {
        return "redirect:/student/documents";
    }

    @GetMapping("/contact")
    public String legacyContact() {
        return "redirect:/contact";
    }

    // ==================== 1. KHÓA HỌC & PHÒNG HỌC VIDEO ====================

    @GetMapping("/courses")
    @Transactional(readOnly = true)
    public String courses(@RequestParam(required = false) String q,
                          HttpSession session, Model model) {
        User student = currentUser(session);
        List<Course> allCourses = courseRepo.findByStatusOrderByCreatedAtDesc(Course.Status.PUBLISHED);
        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            allCourses = allCourses.stream()
                    .filter(c -> c.getTitle().toLowerCase().contains(kw)
                            || (c.getSubjectName() != null && c.getSubjectName().toLowerCase().contains(kw)))
                    .toList();
        }

        Set<Long> enrolledIds = enrollmentRepo.findByStudent(student).stream()
                .map(e -> e.getCourse().getId())
                .collect(Collectors.toSet());

        Map<Long, Integer> progressPercentMap = new HashMap<>();
        for (Course c : allCourses) {
            int total = c.getTotalLessons();
            if (total > 0 && enrolledIds.contains(c.getId())) {
                long done = progressRepo.countByStudentAndCourseAndCompletedTrue(student, c);
                progressPercentMap.put(c.getId(), (int) Math.round((done * 100.0) / total));
            } else {
                progressPercentMap.put(c.getId(), 0);
            }
        }

        model.addAttribute("courses", allCourses);
        model.addAttribute("enrolledIds", enrolledIds);
        model.addAttribute("progressMap", progressPercentMap);
        model.addAttribute("q", q);
        return "student/courses";
    }

    @PostMapping("/courses/{id}/enroll")
    public String enrollCourse(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();
        if (!enrollmentRepo.existsByCourseAndStudent(course, student)) {
            enrollmentRepo.save(CourseEnrollment.builder().course(course).student(student).build());
            ra.addFlashAttribute("successMessage", "Đã ghi danh khóa học \"" + course.getTitle() + "\".");
        }
        return "redirect:/student/courses/" + id + "/learn";
    }

    @GetMapping("/courses/{id}/learn")
    @Transactional
    public String learnCourse(@PathVariable Long id,
                              @RequestParam(required = false) Long lessonId,
                              HttpSession session, Model model) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();

        if (student.getRole() == User.Role.STUDENT
                && !enrollmentRepo.existsByCourseAndStudent(course, student)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn chưa ghi danh khóa học này.");
        }

        List<CourseLesson> allLessons = lessonRepo.findByCourseOrderByPositionAsc(course);
        CourseLesson activeLesson = null;
        if (lessonId != null) {
            activeLesson = allLessons.stream().filter(l -> l.getId().equals(lessonId)).findFirst().orElse(null);
        }
        if (activeLesson == null && !allLessons.isEmpty()) {
            activeLesson = allLessons.get(0);
        }

        List<LessonProgress> courseProgress = progressRepo.findByStudentAndCourse(student, course);
        Set<Long> completedLessonIds = courseProgress.stream()
                .filter(LessonProgress::isCompleted)
                .map(p -> p.getLesson().getId())
                .collect(Collectors.toSet());
        Long activeLessonId = activeLesson == null ? null : activeLesson.getId();
        int activePosition = activeLessonId == null ? 0 : courseProgress.stream()
                .filter(p -> p.getLesson().getId().equals(activeLessonId))
                .mapToInt(LessonProgress::getLastPositionSeconds)
                .findFirst().orElse(0);

        List<VideoInteraction> interactions = activeLesson != null
                ? interactionRepo.findByLessonOrderByTimestampSecondsAsc(activeLesson)
                : List.of();

        List<LessonDiscussion> discussions = activeLesson != null
                ? discussionRepo.findByLessonAndParentIsNullOrderByPinnedDescCreatedAtDesc(activeLesson)
                : List.of();

        List<Document> lessonDocs = activeLesson != null
                ? docRepo.findByLessonOrderByCreatedAtDesc(activeLesson)
                : List.of();

        List<Exam> lessonExams = activeLesson != null
                ? examRepo.findByLessonOrderByCreatedAtDesc(activeLesson)
                : List.of();

        model.addAttribute("course", course);
        model.addAttribute("activeLesson", activeLesson);
        model.addAttribute("completedLessonIds", completedLessonIds);
        model.addAttribute("activePosition", activePosition);
        model.addAttribute("interactions", interactions);
        model.addAttribute("discussions", discussions);
        model.addAttribute("lessonDocs", lessonDocs);
        model.addAttribute("lessonExams", lessonExams);
        model.addAttribute("totalLessons", allLessons.size());
        model.addAttribute("completedCount", completedLessonIds.size());
        return "student/learn";
    }

    // ==================== 2. KỲ THI, BÁO DANH & ÔN LUYỆN ====================

    @GetMapping("/exams")
    @Transactional(readOnly = true)
    public String exams(@RequestParam(required = false) String type,
                        HttpSession session, Model model) {
        User student = currentUser(session);
        List<Exam> exams = examRepo.findByStatusOrderByCreatedAtDesc(Exam.Status.PUBLISHED);
        if ("EXAM".equalsIgnoreCase(type)) {
            exams = exams.stream().filter(e -> e.getType() == Exam.ExamType.EXAM).toList();
        } else if ("PRACTICE".equalsIgnoreCase(type)) {
            exams = exams.stream().filter(e -> e.getType() == Exam.ExamType.PRACTICE).toList();
        }

        Map<Long, Long> attemptCountMap = new HashMap<>();
        for (Exam e : exams) {
            attemptCountMap.put(e.getId(), attemptRepo.countByExamAndStudentAndStatusNot(e, student, ExamAttempt.Status.DOING));
        }

        model.addAttribute("exams", exams);
        model.addAttribute("attemptCountMap", attemptCountMap);
        model.addAttribute("selectedType", type != null ? type : "ALL");
        return "student/exams";
    }

    @GetMapping("/exams/{id}/identify")
    @Transactional(readOnly = true)
    public String identifyBeforeExam(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        Exam exam = examRepo.findById(id).orElseThrow();

        long usedAttempts = attemptRepo.countByExamAndStudentAndStatusNot(exam, student, ExamAttempt.Status.DOING);
        if (usedAttempts >= exam.getMaxAttempts() && student.getRole() == User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Bạn đã sử dụng hết số lượt làm bài cho phép (" + exam.getMaxAttempts() + " lượt).");
            return "redirect:/student/exams";
        }

        model.addAttribute("exam", exam);
        model.addAttribute("student", student);
        model.addAttribute("usedAttempts", usedAttempts);
        return "student/exam-identify";
    }

    @GetMapping("/exams/{id}/take")
    @Transactional
    public String takeExam(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        Exam exam = examRepo.findById(id).orElseThrow();

        long usedAttempts = attemptRepo.countByExamAndStudentAndStatusNot(exam, student, ExamAttempt.Status.DOING);
        if (usedAttempts >= exam.getMaxAttempts() && student.getRole() == User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Bạn đã sử dụng hết số lượt làm bài cho phép (" + exam.getMaxAttempts() + " lượt).");
            return "redirect:/student/exams";
        }

        double maxPossible = exam.getQuestions().stream().mapToDouble(Question::getScore).sum();
        ExamAttempt attempt = attemptRepo.save(ExamAttempt.builder()
                .exam(exam)
                .student(student)
                .startTime(LocalDateTime.now())
                .maxPossibleScore(maxPossible > 0 ? maxPossible : 10.0)
                .status(ExamAttempt.Status.DOING)
                .build());

        List<Question> questions = new ArrayList<>(exam.getQuestions());
        if (exam.isShuffleQuestions()) {
            Collections.shuffle(questions);
        }

        Map<Long, List<QuestionOption>> optionsMap = new HashMap<>();
        for (Question q : questions) {
            List<QuestionOption> opts = new ArrayList<>(q.getOptions());
            if (exam.isShuffleAnswers()) {
                Collections.shuffle(opts);
            }
            optionsMap.put(q.getId(), opts);
        }

        model.addAttribute("exam", exam);
        model.addAttribute("attempt", attempt);
        model.addAttribute("questions", questions);
        model.addAttribute("optionsMap", optionsMap);
        return "student/take-exam";
    }

    @PostMapping("/attempts/{attemptId}/submit")
    @Transactional
    public String submitExam(@PathVariable Long attemptId,
                             HttpServletRequest request,
                             HttpSession session,
                             RedirectAttributes ra) {
        User student = currentUser(session);
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElseThrow();
        if (!attempt.getStudent().getId().equals(student.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền nộp lượt thi này.");
        }
        if (attempt.getStatus() != ExamAttempt.Status.DOING) {
            return "redirect:/student/attempts/" + attemptId + "/result";
        }

        Exam exam = attempt.getExam();
        double totalScore = 0.0;

        for (Question q : exam.getQuestions()) {
            AttemptAnswer ans = AttemptAnswer.builder()
                    .attempt(attempt)
                    .question(q)
                    .build();

            if (q.getQuestionType() == Question.QuestionType.SINGLE_CHOICE) {
                String val = request.getParameter("q_" + q.getId());
                if (val != null && !val.isBlank()) {
                    Long optId = Long.parseLong(val);
                    QuestionOption chosen = q.getOptions().stream()
                            .filter(o -> o.getId().equals(optId))
                            .findFirst().orElse(null);
                    ans.setSelectedOption(chosen);
                    if (chosen != null && chosen.isCorrect()) {
                        ans.setAchievedScore(q.getScore());
                        totalScore += q.getScore();
                    }
                }
            } else if (q.getQuestionType() == Question.QuestionType.MULTI_CHOICE) {
                String[] vals = request.getParameterValues("q_" + q.getId());
                if (vals != null && vals.length > 0) {
                    Set<Long> selectedIds = Arrays.stream(vals).map(Long::parseLong).collect(Collectors.toSet());
                    ans.setSelectedOptionIds(Arrays.stream(vals).collect(Collectors.joining(",")));

                    Set<Long> correctIds = q.getOptions().stream()
                            .filter(QuestionOption::isCorrect)
                            .map(QuestionOption::getId)
                            .collect(Collectors.toSet());
                    if (selectedIds.equals(correctIds)) {
                        ans.setAchievedScore(q.getScore());
                        totalScore += q.getScore();
                    }
                }
            } else {
                String textVal = request.getParameter("q_" + q.getId());
                ans.setTextAnswer(textVal);
            }

            attempt.getAnswers().add(ans);
        }

        attempt.setTotalScore(totalScore);
        attempt.setSubmitTime(LocalDateTime.now());
        attempt.setStatus(ExamAttempt.Status.GRADED);
        attemptRepo.save(attempt);

        ra.addFlashAttribute("successMessage", "Đã nộp bài thành công!");
        return "redirect:/student/attempts/" + attemptId + "/result";
    }

    @GetMapping("/attempts/{attemptId}/result")
    @Transactional(readOnly = true)
    public String examResult(@PathVariable Long attemptId, HttpSession session, Model model) {
        User student = currentUser(session);
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElseThrow();
        if (!attempt.getStudent().getId().equals(student.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền xem kết quả này.");
        }
        model.addAttribute("attempt", attempt);
        model.addAttribute("exam", attempt.getExam());
        return "student/exam-result";
    }

    @GetMapping("/stats")
    @Transactional(readOnly = true)
    public String stats(HttpSession session, Model model) {
        User student = currentUser(session);
        List<ExamAttempt> attempts = attemptRepo.findByStudentOrderByStartTimeDesc(student).stream()
                .filter(a -> a.getStatus() != ExamAttempt.Status.DOING)
                .toList();

        double avgScore = attempts.isEmpty() ? 0.0
                : attempts.stream().mapToDouble(a -> a.getMaxPossibleScore() > 0 ? (a.getTotalScore() * 10.0 / a.getMaxPossibleScore()) : 0).average().orElse(0.0);

        model.addAttribute("attempts", attempts);
        model.addAttribute("avgScore", String.format("%.2f", avgScore));
        model.addAttribute("enrolledCount", enrollmentRepo.findByStudent(student).size());
        model.addAttribute("submissionCount", submissionRepo.findByStudentOrderBySubmitTimeDesc(student).size());
        return "student/stats";
    }

    // ==================== 3. BÀI TẬP VỀ NHÀ (TỆP & PHIẾU TRẮC NGHIỆM TỰ CHẤM) ====================

    private boolean canStudentAccessHomework(User student, Homework hw) {
        if (hw.getSchoolClass() == null) {
            return true;
        }
        return hw.getSchoolClass().getStudents().stream()
                .anyMatch(s -> s.getId().equals(student.getId()));
    }

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(@RequestParam(required = false) Long classId,
                            HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        if (student.getRole() != User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Trang nộp bài tập chỉ dành cho tài khoản học sinh.");
            return "redirect:" + AuthInterceptor.homeFor(student);
        }

        List<SchoolClass> myClasses = classRepo.findByStudentsContainingOrderByCreatedAtDesc(student);
        Set<Long> myClassIds = myClasses.stream().map(SchoolClass::getId).collect(Collectors.toSet());

        List<Homework> homeworks = homeworkRepo.findAllByOrderByCreatedAtDesc().stream()
                .filter(hw -> hw.getSchoolClass() == null || myClassIds.contains(hw.getSchoolClass().getId()))
                .toList();

        if (classId != null) {
            if (classId == 0L) {
                homeworks = homeworks.stream().filter(hw -> hw.getSchoolClass() == null).toList();
            } else if (myClassIds.contains(classId)) {
                homeworks = homeworks.stream()
                        .filter(hw -> hw.getSchoolClass() != null && hw.getSchoolClass().getId().equals(classId))
                        .toList();
            } else {
                homeworks = List.of();
            }
        }

        Map<Long, HomeworkSubmission> submissionMap = new HashMap<>();
        for (Homework hw : homeworks) {
            submissionRepo.findByHomeworkAndStudent(hw, student).ifPresent(s -> submissionMap.put(hw.getId(), s));
        }

        model.addAttribute("homeworks", homeworks);
        model.addAttribute("submissionMap", submissionMap);
        model.addAttribute("myClasses", myClasses);
        model.addAttribute("selectedClassId", classId);
        return "student/homeworks";
    }

    @PostMapping("/homeworks/{id}/submit")
    @Transactional
    public String submitHomework(@PathVariable Long id,
                                 @RequestParam(required = false) String content,
                                 @RequestParam(required = false) MultipartFile file,
                                 HttpServletRequest request,
                                 HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        if (student.getRole() != User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Chỉ tài khoản học sinh mới có thể nộp bài tập.");
            return "redirect:" + AuthInterceptor.homeFor(student);
        }

        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/student/homeworks";
        }
        if (!canStudentAccessHomework(student, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không thuộc lớp học được giao bài tập này nên không thể nộp bài.");
            return "redirect:/student/homeworks";
        }

        Optional<HomeworkSubmission> existingOpt = submissionRepo.findByHomeworkAndStudent(hw, student);
        boolean isResubmit = existingOpt.isPresent();
        HomeworkSubmission sub = existingOpt
                .orElse(HomeworkSubmission.builder().homework(hw).student(student).build());

        LocalDateTime now = LocalDateTime.now();
        boolean late = hw.getDeadline() != null && now.isAfter(hw.getDeadline());

        if ("answers".equalsIgnoreCase(hw.getSubmissionMode()) && hw.getAnswerKey() != null) {
            String[] keys = hw.getAnswerKeyArray();
            List<String> studentAnswers = new ArrayList<>();
            int correct = 0;
            int blankCount = 0;
            for (int i = 0; i < keys.length; i++) {
                String ans = request.getParameter("ans_" + i);
                String norm = (ans != null && !ans.isBlank()) ? ans.trim().toUpperCase() : "-";
                if ("-".equals(norm)) {
                    blankCount++;
                }
                studentAnswers.add(norm);
                if (keys[i].trim().equalsIgnoreCase(norm)) {
                    correct++;
                }
            }
            double autoScore = keys.length > 0 ? Math.round((correct * 10.0 / keys.length) * 100.0) / 100.0 : 0.0;
            autoScore = Math.max(0.0, Math.min(10.0, autoScore));

            sub.setAnswers(String.join(",", studentAnswers));
            String summary = "Phiếu trả lời: " + String.join(", ", studentAnswers)
                    + " (Đúng " + correct + "/" + keys.length + " câu"
                    + (blankCount > 0 ? ", bỏ trống " + blankCount + " câu" : "") + ")";
            sub.setContent(summary);
            sub.setScore(autoScore);
            sub.setSubmitTime(now);
            submissionRepo.save(sub);

            String actionLabel = isResubmit ? "Đã cập nhật phiếu trắc nghiệm" : "Đã nộp phiếu trắc nghiệm";
            String lateNote = late ? " (Nộp muộn sau hạn)" : "";
            if (late) {
                ra.addFlashAttribute("warningMessage", actionLabel + lateNote + "! Điểm tự động: " + autoScore + "/10.");
            } else {
                ra.addFlashAttribute("successMessage", actionLabel + "! Điểm tự động: " + autoScore + "/10.");
            }
            return "redirect:/student/homeworks";
        }

        String fileUrl = fileStorageService.store(file, "homeworks");
        if ((content == null || content.isBlank()) && fileUrl == null) {
            ra.addFlashAttribute("errorMessage", "Vui lòng nhập nội dung bài làm hoặc đính kèm tệp.");
            return "redirect:/student/homeworks";
        }

        if (content != null && !content.isBlank()) sub.setContent(content.trim());
        if (fileUrl != null) sub.setFileUrl(fileUrl);
        sub.setSubmitTime(now);

        submissionRepo.save(sub);
        String actionLabel = isResubmit ? "Đã nộp lại bài tập" : "Đã nộp bài tập";
        if (late) {
            ra.addFlashAttribute("warningMessage", actionLabel + " \"" + hw.getTitle() + "\" (Nộp muộn sau hạn).");
        } else {
            ra.addFlashAttribute("successMessage", actionLabel + " \"" + hw.getTitle() + "\" đúng hạn.");
        }
        return "redirect:/student/homeworks";
    }

    // ==================== 4. LỚP HỌC CỦA TÔI ====================

    @GetMapping("/classes")
    @Transactional(readOnly = true)
    public String classes(HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        if (student.getRole() != User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Trang lớp học sinh chỉ dành cho tài khoản học sinh.");
            return "redirect:" + AuthInterceptor.homeFor(student);
        }
        model.addAttribute("classes", classRepo.findByStudentsContainingOrderByCreatedAtDesc(student));
        return "student/classes";
    }

    @PostMapping("/classes/join")
    @Transactional
    public String joinClass(@RequestParam(required = false) String joinCode, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        if (student.getRole() != User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Chỉ tài khoản học sinh mới có thể tham gia lớp bằng mã.");
            return "redirect:" + AuthInterceptor.homeFor(student);
        }
        if (joinCode == null || joinCode.trim().isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Vui lòng nhập mã lớp học.");
            return "redirect:/student/classes";
        }
        String normalizedCode = joinCode.trim().toUpperCase();
        var clsOpt = classRepo.findByJoinCode(normalizedCode);
        if (clsOpt.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Mã lớp \"" + normalizedCode + "\" không tồn tại.");
            return "redirect:/student/classes";
        }
        SchoolClass cls = clsOpt.get();
        if (cls.isLocked()) {
            ra.addFlashAttribute("warningMessage", "Lớp học \"" + cls.getClassName() + "\" hiện đang bị khóa, không thể tham gia.");
            return "redirect:/student/classes";
        }
        boolean alreadyJoined = cls.getStudents().stream()
                .anyMatch(s -> s.getId().equals(student.getId()));
        if (alreadyJoined) {
            ra.addFlashAttribute("infoMessage", "Bạn đã tham gia lớp \"" + cls.getClassName() + "\" trước đó rồi.");
            return "redirect:/student/classes";
        }
        cls.getStudents().add(student);
        classRepo.save(cls);
        ra.addFlashAttribute("successMessage", "Đã tham gia lớp \"" + cls.getClassName() + "\" thành công.");
        return "redirect:/student/classes";
    }

    @PostMapping("/classes/{id}/leave")
    @Transactional
    public String leaveClass(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        if (student.getRole() != User.Role.STUDENT) {
            ra.addFlashAttribute("warningMessage", "Chỉ tài khoản học sinh mới có thể rời khỏi lớp.");
            return "redirect:" + AuthInterceptor.homeFor(student);
        }
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/student/classes";
        }
        boolean removed = cls.getStudents().removeIf(s -> s.getId().equals(student.getId()));
        if (!removed) {
            ra.addFlashAttribute("warningMessage", "Bạn không phải là thành viên của lớp học này.");
            return "redirect:/student/classes";
        }
        classRepo.save(cls);
        ra.addFlashAttribute("infoMessage", "Đã rời khỏi lớp \"" + cls.getClassName() + "\".");
        return "redirect:/student/classes";
    }

    // ==================== 5. KHO HỌC LIỆU ====================

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(@RequestParam(required = false) String q,
                            @RequestParam(required = false, defaultValue = "ALL") String type,
                            @RequestParam(required = false) Long folderId,
                            HttpSession session, Model model) {
        User student = currentUser(session);

        // distinct(): câu query JOIN theo học sinh của lớp nên một tài liệu có thể bị lặp nhiều dòng
        List<Document> docs = docRepo.findVisibleToStudent(student).stream().distinct().toList();

        // Danh sách thư mục lấy trước khi lọc để dropdown luôn đầy đủ
        List<Folder> folders = docs.stream()
                .map(Document::getFolder)
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(Folder::getId, f -> f, (a, b) -> a))
                .values().stream()
                .sorted(Comparator.comparing(Folder::getName))
                .toList();

        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            docs = docs.stream().filter(d -> d.getTitle().toLowerCase().contains(kw)).toList();
        }
        if (!"ALL".equalsIgnoreCase(type)) {
            docs = docs.stream().filter(d -> type.equalsIgnoreCase(d.getFileType())).toList();
        }
        if (folderId != null) {
            docs = docs.stream()
                    .filter(d -> d.getFolder() != null && d.getFolder().getId().equals(folderId))
                    .toList();
        }

        model.addAttribute("documents", docs);
        model.addAttribute("folders", folders);
        model.addAttribute("q", q);
        model.addAttribute("selectedType", type);
        model.addAttribute("selectedFolderId", folderId);
        return "student/documents";
    }
}
