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

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(HttpSession session, Model model) {
        User student = currentUser(session);
        List<Homework> homeworks = homeworkRepo.findAllByOrderByCreatedAtDesc();
        Map<Long, HomeworkSubmission> submissionMap = new HashMap<>();
        for (Homework hw : homeworks) {
            submissionRepo.findByHomeworkAndStudent(hw, student).ifPresent(s -> submissionMap.put(hw.getId(), s));
        }

        model.addAttribute("homeworks", homeworks);
        model.addAttribute("submissionMap", submissionMap);
        return "student/homeworks";
    }

    @PostMapping("/homeworks/{id}/submit")
    public String submitHomework(@PathVariable Long id,
                                 @RequestParam(required = false) String content,
                                 @RequestParam(required = false) MultipartFile file,
                                 HttpServletRequest request,
                                 HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElseThrow();

        HomeworkSubmission sub = submissionRepo.findByHomeworkAndStudent(hw, student)
                .orElse(HomeworkSubmission.builder().homework(hw).student(student).build());

        if ("answers".equalsIgnoreCase(hw.getSubmissionMode()) && hw.getAnswerKey() != null) {
            String[] keys = hw.getAnswerKeyArray();
            List<String> studentAnswers = new ArrayList<>();
            int correct = 0;
            for (int i = 0; i < keys.length; i++) {
                String ans = request.getParameter("ans_" + i);
                String norm = ans != null ? ans.trim().toUpperCase() : "-";
                studentAnswers.add(norm);
                if (keys[i].trim().equalsIgnoreCase(norm)) {
                    correct++;
                }
            }
            double autoScore = keys.length > 0 ? Math.round((correct * 10.0 / keys.length) * 100.0) / 100.0 : 0.0;
            sub.setAnswers(String.join(",", studentAnswers));
            sub.setContent("Phiếu trả lời: " + String.join(", ", studentAnswers) + " (Đúng " + correct + "/" + keys.length + " câu)");
            sub.setScore(autoScore);
            sub.setSubmitTime(LocalDateTime.now());
            submissionRepo.save(sub);
            ra.addFlashAttribute("successMessage", "Đã nộp phiếu trắc nghiệm! Điểm tự động: " + autoScore + "/10.");
            return "redirect:/student/homeworks";
        }

        String fileUrl = fileStorageService.store(file, "homeworks");
        if ((content == null || content.isBlank()) && fileUrl == null) {
            ra.addFlashAttribute("errorMessage", "Vui lòng nhập nội dung bài làm hoặc đính kèm tệp.");
            return "redirect:/student/homeworks";
        }

        if (content != null && !content.isBlank()) sub.setContent(content.trim());
        if (fileUrl != null) sub.setFileUrl(fileUrl);
        sub.setSubmitTime(LocalDateTime.now());

        submissionRepo.save(sub);
        ra.addFlashAttribute("successMessage", "Đã nộp bài tập \"" + hw.getTitle() + "\".");
        return "redirect:/student/homeworks";
    }

    // ==================== 4. LỚP HỌC CỦA TÔI ====================

    @GetMapping("/classes")
    @Transactional(readOnly = true)
    public String classes(HttpSession session, Model model) {
        User student = currentUser(session);
        model.addAttribute("classes", classRepo.findByStudentsContainingOrderByCreatedAtDesc(student));
        return "student/classes";
    }

    @PostMapping("/classes/join")
    @Transactional
    public String joinClass(@RequestParam String joinCode, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        var clsOpt = classRepo.findByJoinCode(joinCode.trim().toUpperCase());
        if (clsOpt.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Mã lớp \"" + joinCode + "\" không tồn tại.");
            return "redirect:/student/classes";
        }
        SchoolClass cls = clsOpt.get();
        if (cls.isLocked()) {
            ra.addFlashAttribute("warningMessage", "Lớp học \"" + cls.getClassName() + "\" hiện đang bị khóa.");
            return "redirect:/student/classes";
        }
        if (cls.getStudents().add(student)) {
            classRepo.save(cls);
            ra.addFlashAttribute("successMessage", "Đã tham gia lớp \"" + cls.getClassName() + "\".");
        } else {
            ra.addFlashAttribute("infoMessage", "Bạn đã ở trong lớp này rồi.");
        }
        return "redirect:/student/classes";
    }

    @PostMapping("/classes/{id}/leave")
    @Transactional
    public String leaveClass(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElseThrow();
        cls.getStudents().remove(student);
        classRepo.save(cls);
        ra.addFlashAttribute("infoMessage", "Đã rời khỏi lớp \"" + cls.getClassName() + "\".");
        return "redirect:/student/classes";
    }

    // ==================== 5. KHO HỌC LIỆU ====================

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(@RequestParam(required = false) String q,
                            @RequestParam(required = false, defaultValue = "ALL") String type,
                            HttpSession session, Model model) {
        User student = currentUser(session);
        List<Document> docs = docRepo.findVisibleToStudent(student);
        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            docs = docs.stream().filter(d -> d.getTitle().toLowerCase().contains(kw)).toList();
        }
        if (!"ALL".equalsIgnoreCase(type)) {
            docs = docs.stream().filter(d -> type.equalsIgnoreCase(d.getFileType())).toList();
        }

        model.addAttribute("documents", docs);
        model.addAttribute("q", q);
        model.addAttribute("selectedType", type);
        return "student/documents";
    }
}
