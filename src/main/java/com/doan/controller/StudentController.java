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
    private final VideoInteractionResponseRepository interactionResponseRepo;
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

    /**
     * Quy tắc hiển thị & ghi danh khóa học cho học sinh:
     * - Khóa học gắn lớp (schoolClass != null): chỉ học sinh thuộc lớp đó mới được xem & ghi danh.
     * - Khóa học không gắn lớp (schoolClass == null): mở tự do khi isPublic = true.
     */
    private boolean canStudentAccessCourse(User user, Course course) {
        if (user.getRole() != User.Role.STUDENT) return true;
        if (course.getSchoolClass() != null) {
            return course.getSchoolClass().getStudents().stream()
                    .anyMatch(s -> s.getId().equals(user.getId()));
        }
        return course.isPublic();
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
        List<Course> allCourses = courseRepo.findByStatusOrderByCreatedAtDesc(Course.Status.PUBLISHED).stream()
                .filter(c -> canStudentAccessCourse(student, c))
                .toList();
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
            List<CourseLesson> cLessons = lessonRepo.findByCourseOrderByPositionAsc(c);
            if (!cLessons.isEmpty() && enrolledIds.contains(c.getId())) {
                List<LessonProgress> cProgs = progressRepo.findByStudentAndCourse(student, c);
                int sumPct = 0;
                for (CourseLesson ls : cLessons) {
                    LessonProgress p = cProgs.stream()
                            .filter(pr -> pr.getLesson().getId().equals(ls.getId()))
                            .findFirst().orElse(null);
                    if (p == null) continue;
                    if (p.isCompleted()) sumPct += 100;
                    else if (ls.getDurationSeconds() > 0) {
                        sumPct += Math.min(99, (int) Math.round((p.getLastPositionSeconds() * 100.0) / ls.getDurationSeconds()));
                    }
                }
                progressPercentMap.put(c.getId(), (int) Math.round(sumPct * 1.0 / cLessons.size()));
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

    @GetMapping("/courses/{id}")
    @Transactional(readOnly = true)
    public String courseOverview(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();
        if (!canStudentAccessCourse(student, course)) {
            String clsMsg = course.getSchoolClass() != null
                    ? "Khóa học này chỉ dành cho học sinh thuộc lớp \"" + course.getSchoolClass().getClassName() + "\"."
                    : "Khóa học này hiện không mở công khai.";
            ra.addFlashAttribute("errorMessage", clsMsg);
            return "redirect:/student/courses";
        }
        List<CourseLesson> allLessons = lessonRepo.findByCourseOrderByPositionAsc(course);
        boolean isEnrolled = student.getRole() != User.Role.STUDENT
                || enrollmentRepo.existsByCourseAndStudent(course, student);

        List<LessonProgress> courseProgress = isEnrolled
                ? progressRepo.findByStudentAndCourse(student, course)
                : List.of();
        Set<Long> completedLessonIds = courseProgress.stream()
                .filter(LessonProgress::isCompleted)
                .map(p -> p.getLesson().getId())
                .collect(Collectors.toSet());

        Map<Long, Integer> lessonPercentMap = new HashMap<>();
        Map<Long, Integer> lessonInteractionCountMap = new HashMap<>();
        Map<Long, Integer> lessonAttachmentCountMap = new HashMap<>();
        int courseViTotal = 0;
        int courseViAnswered = 0;
        int courseViCorrect = 0;

        for (CourseLesson ls : allLessons) {
            int pct = 0;
            if (completedLessonIds.contains(ls.getId())) {
                pct = 100;
            } else if (isEnrolled) {
                int pos = courseProgress.stream()
                        .filter(p -> p.getLesson().getId().equals(ls.getId()))
                        .mapToInt(LessonProgress::getLastPositionSeconds)
                        .findFirst().orElse(0);
                pct = ls.getDurationSeconds() > 0
                        ? Math.min(100, (int) Math.round((pos * 100.0) / ls.getDurationSeconds()))
                        : 0;
            }
            lessonPercentMap.put(ls.getId(), pct);

            int qCount = interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls).size();
            lessonInteractionCountMap.put(ls.getId(), qCount);
            courseViTotal += qCount;

            int attCount = docRepo.findByLessonOrderByCreatedAtDesc(ls).size()
                    + examRepo.findByLessonOrderByCreatedAtDesc(ls).size();
            lessonAttachmentCountMap.put(ls.getId(), attCount);

            if (isEnrolled && qCount > 0) {
                List<VideoInteractionResponse> resps = interactionResponseRepo.findByStudentAndInteractionLesson(student, ls);
                courseViAnswered += resps.size();
                courseViCorrect += (int) resps.stream().filter(VideoInteractionResponse::isCorrect).count();
            }
        }

        // Tìm bài học đang học dở gần nhất (hoặc bài chưa hoàn thành đầu tiên)
        Long resumeLessonId = null;
        if (isEnrolled && !allLessons.isEmpty()) {
            resumeLessonId = courseProgress.stream()
                    .filter(p -> !p.isCompleted() && p.getLastPositionSeconds() > 0)
                    .sorted(Comparator.comparing(LessonProgress::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                    .map(p -> p.getLesson().getId())
                    .findFirst()
                    .orElse(null);
            if (resumeLessonId == null) {
                resumeLessonId = allLessons.stream()
                        .filter(ls -> !completedLessonIds.contains(ls.getId()))
                        .map(CourseLesson::getId)
                        .findFirst()
                        .orElse(allLessons.get(0).getId());
            }
        }

        int courseProgressPercent = allLessons.isEmpty() ? 0
                : (int) Math.round(lessonPercentMap.values().stream().mapToInt(Integer::intValue).sum() * 1.0 / allLessons.size());
        double courseViScore10 = courseViTotal > 0
                ? Math.round((courseViCorrect * 100.0) / courseViTotal) / 10.0
                : 0.0;

        model.addAttribute("course", course);
        model.addAttribute("allLessons", allLessons);
        model.addAttribute("isEnrolled", isEnrolled);
        model.addAttribute("enrolledCount", enrollmentRepo.countByCourse(course));
        model.addAttribute("completedLessonIds", completedLessonIds);
        model.addAttribute("lessonPercentMap", lessonPercentMap);
        model.addAttribute("lessonInteractionCountMap", lessonInteractionCountMap);
        model.addAttribute("lessonAttachmentCountMap", lessonAttachmentCountMap);
        model.addAttribute("courseProgressPercent", courseProgressPercent);
        model.addAttribute("completedCount", completedLessonIds.size());
        model.addAttribute("totalLessons", allLessons.size());
        model.addAttribute("resumeLessonId", resumeLessonId);
        model.addAttribute("courseViTotal", courseViTotal);
        model.addAttribute("courseViAnswered", courseViAnswered);
        model.addAttribute("courseViCorrect", courseViCorrect);
        model.addAttribute("courseViScore10", String.format("%.1f", courseViScore10));
        return "student/course-detail";
    }

    @PostMapping("/courses/{id}/enroll")
    @Transactional
    public String enrollCourse(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();
        if (course.getStatus() != Course.Status.PUBLISHED && student.getRole() == User.Role.STUDENT) {
            ra.addFlashAttribute("errorMessage", "Khóa học này hiện chưa được xuất bản.");
            return "redirect:/student/courses";
        }
        if (!canStudentAccessCourse(student, course)) {
            String clsMsg = course.getSchoolClass() != null
                    ? "Bạn không thuộc lớp \"" + course.getSchoolClass().getClassName() + "\" nên không thể ghi danh khóa học này."
                    : "Khóa học này hiện không mở công khai để tự ghi danh.";
            ra.addFlashAttribute("errorMessage", clsMsg);
            return "redirect:/student/courses";
        }
        if (!enrollmentRepo.existsByCourseAndStudent(course, student)) {
            enrollmentRepo.save(CourseEnrollment.builder().course(course).student(student).build());
            ra.addFlashAttribute("successMessage", "Đã ghi danh khóa học \"" + course.getTitle() + "\".");
        }
        return "redirect:/student/courses/" + id + "/learn";
    }

    @PostMapping("/courses/{id}/leave")
    @Transactional
    public String leaveCourse(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();
        enrollmentRepo.findByCourseAndStudent(course, student).ifPresent(enrollmentRepo::delete);
        ra.addFlashAttribute("infoMessage", "Bạn đã rời khỏi khóa học \"" + course.getTitle() + "\".");
        return "redirect:/student/courses/" + id;
    }

    @GetMapping("/courses/{id}/learn")
    @Transactional
    public String learnCourse(@PathVariable Long id,
                              @RequestParam(required = false) Long lessonId,
                              HttpSession session, Model model) {
        User student = currentUser(session);
        Course course = courseRepo.findById(id).orElseThrow();

        if (student.getRole() == User.Role.STUDENT) {
            if (!canStudentAccessCourse(student, course)) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN,
                        "Bạn không thuộc lớp học được cấp quyền truy cập khóa học này.");
            }
            if (!enrollmentRepo.existsByCourseAndStudent(course, student)) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.FORBIDDEN, "Bạn chưa ghi danh khóa học này.");
            }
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

        Map<Long, Integer> lessonPercentMap = new HashMap<>();
        Map<Long, Integer> lessonInteractionCountMap = new HashMap<>();
        for (CourseLesson ls : allLessons) {
            int pct;
            if (completedLessonIds.contains(ls.getId())) {
                pct = 100;
            } else {
                int pos = courseProgress.stream()
                        .filter(p -> p.getLesson().getId().equals(ls.getId()))
                        .mapToInt(LessonProgress::getLastPositionSeconds)
                        .findFirst().orElse(0);
                pct = ls.getDurationSeconds() > 0 ? Math.min(100, (int) Math.round((pos * 100.0) / ls.getDurationSeconds())) : 0;
            }
            lessonPercentMap.put(ls.getId(), pct);
            lessonInteractionCountMap.put(ls.getId(), interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls).size());
        }

        List<VideoInteraction> interactions = activeLesson != null
                ? interactionRepo.findByLessonOrderByTimestampSecondsAsc(activeLesson)
                : List.of();

        Map<Long, VideoInteractionResponse> interactionResponseMap = new HashMap<>();
        if (activeLesson != null) {
            for (VideoInteractionResponse r : interactionResponseRepo.findByStudentAndInteractionLesson(student, activeLesson)) {
                interactionResponseMap.put(r.getInteraction().getId(), r);
            }
        }
        int viTotal = interactions.size();
        int viAnswered = interactionResponseMap.size();
        long viCorrect = interactionResponseMap.values().stream().filter(VideoInteractionResponse::isCorrect).count();
        double viScore10 = viTotal > 0 ? Math.round((viCorrect * 100.0) / viTotal) / 10.0 : 0.0;

        CourseLesson prevLesson = null;
        CourseLesson nextLesson = null;
        if (activeLesson != null) {
            for (int i = 0; i < allLessons.size(); i++) {
                if (allLessons.get(i).getId().equals(activeLesson.getId())) {
                    if (i > 0) prevLesson = allLessons.get(i - 1);
                    if (i + 1 < allLessons.size()) nextLesson = allLessons.get(i + 1);
                    break;
                }
            }
        }
        int courseProgressPercent = allLessons.isEmpty() ? 0
                : (int) Math.round(lessonPercentMap.values().stream().mapToInt(Integer::intValue).sum() * 1.0 / allLessons.size());
        boolean effectivePreventSkip = activeLesson != null
                && activeLesson.isPreventSkip()
                && !completedLessonIds.contains(activeLesson.getId());
        model.addAttribute("effectivePreventSkip", effectivePreventSkip);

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
        model.addAttribute("prevLesson", prevLesson);
        model.addAttribute("nextLesson", nextLesson);
        model.addAttribute("courseProgressPercent", courseProgressPercent);
        model.addAttribute("completedLessonIds", completedLessonIds);
        model.addAttribute("lessonPercentMap", lessonPercentMap);
        model.addAttribute("lessonInteractionCountMap", lessonInteractionCountMap);
        model.addAttribute("activePosition", activePosition);
        model.addAttribute("interactions", interactions);
        model.addAttribute("interactionResponseMap", interactionResponseMap);
        model.addAttribute("viTotal", viTotal);
        model.addAttribute("viAnswered", viAnswered);
        model.addAttribute("viCorrect", viCorrect);
        model.addAttribute("viScore10", String.format("%.1f", viScore10));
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

        List<ExamAttempt> myCompletedAttempts = attemptRepo.findByStudentOrderByStartTimeDesc(student).stream()
                .filter(a -> a.getStatus() != ExamAttempt.Status.DOING)
                .toList();
        Map<Long, ExamAttempt> latestAttemptMap = new HashMap<>();
        for (ExamAttempt a : myCompletedAttempts) {
            latestAttemptMap.putIfAbsent(a.getExam().getId(), a);
        }

        model.addAttribute("exams", exams);
        model.addAttribute("attemptCountMap", attemptCountMap);
        model.addAttribute("latestAttemptMap", latestAttemptMap);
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

        double maxPossible = Math.round(exam.getQuestions().stream().mapToDouble(Question::getScore).sum() * 100.0) / 100.0;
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

        attempt.setTotalScore(Math.round(totalScore * 100.0) / 100.0);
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
