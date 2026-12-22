package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.ExamSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Học sinh: danh sách kỳ thi, báo danh, làm bài có giám sát chống gian lận,
 * xem kết quả và ôn luyện trực tuyến (chấm ngay từng câu, ôn lại câu sai).
 */
@Controller
@RequestMapping("/student")
@RequiredArgsConstructor
public class StudentExamController {

    private final UserRepository userRepo;
    private final ExamRepository examRepo;
    private final ExamAttemptRepository attemptRepo;
    private final AttemptAnswerRepository answerRepo;
    private final CheatLogRepository cheatLogRepo;
    private final ExamSessionService examSessionService;

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }

    /** Giáo viên / quản trị được xem thử mà không bị giới hạn. */
    private static boolean isStaff(User u) {
        return u.getRole() == User.Role.TEACHER || u.getRole() == User.Role.ADMIN;
    }

    // ==================== DANH SÁCH ====================

    @GetMapping("/exams")
    @Transactional
    public String exams(@RequestParam(required = false) String type,
                        HttpSession session, Model model) {
        User student = currentUser(session);
        List<Exam> exams = examRepo.findByStatusOrderByCreatedAtDesc(Exam.Status.PUBLISHED);
        if ("EXAM".equalsIgnoreCase(type)) {
            exams = exams.stream().filter(e -> e.getType() == Exam.ExamType.EXAM).toList();
        } else if ("PRACTICE".equalsIgnoreCase(type)) {
            exams = exams.stream().filter(e -> e.getType() == Exam.ExamType.PRACTICE).toList();
        }

        LocalDateTime now = LocalDateTime.now();
        Map<Long, Long> attemptCountMap = new HashMap<>();
        Map<Long, Long> inProgressMap = new HashMap<>();
        Map<Long, String> stateMap = new HashMap<>();
        for (Exam e : exams) {
            attemptRepo.findFirstByExamAndStudentAndStatusOrderByStartTimeDesc(e, student, ExamAttempt.Status.DOING)
                    .ifPresent(a -> {
                        if (!examSessionService.finalizeIfExpired(a)) inProgressMap.put(e.getId(), a.getId());
                    });
            attemptCountMap.put(e.getId(), attemptRepo.countUsedAttempts(e, student));
            stateMap.put(e.getId(), e.isNotStartedAt(now) ? "UPCOMING" : e.isEndedAt(now) ? "ENDED" : "OPEN");
        }

        model.addAttribute("exams", exams);
        model.addAttribute("attemptCountMap", attemptCountMap);
        model.addAttribute("inProgressMap", inProgressMap);
        model.addAttribute("stateMap", stateMap);
        model.addAttribute("selectedType", type != null ? type.toUpperCase() : "ALL");
        model.addAttribute("mistakeCount", mistakeQuestions(student).size());
        return "student/exams";
    }

    // ==================== BÁO DANH & BẮT ĐẦU ====================

    /** Kiểm tra điều kiện vào thi. Trả về thông báo lỗi hoặc null nếu hợp lệ. */
    private String checkCanStart(Exam exam, User student) {
        if (isStaff(student)) return null;
        LocalDateTime now = LocalDateTime.now();
        if (exam.getStatus() != Exam.Status.PUBLISHED) return "Đề thi này chưa mở hoặc đã đóng.";
        if (exam.isNotStartedAt(now)) return "Đề thi chưa đến giờ mở.";
        if (exam.isEndedAt(now)) return "Đề thi đã hết thời gian làm bài.";
        if (exam.getQuestions().isEmpty()) return "Đề thi chưa có câu hỏi.";
        long used = attemptRepo.countUsedAttempts(exam, student);
        if (used >= exam.getMaxAttempts()) {
            return "Bạn đã sử dụng hết số lượt làm bài cho phép (" + exam.getMaxAttempts() + " lượt).";
        }
        return null;
    }

    @GetMapping("/exams/{id}/identify")
    @Transactional
    public String identifyBeforeExam(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        Exam exam = examRepo.findById(id).orElseThrow();

        Optional<ExamAttempt> doing = attemptRepo
                .findFirstByExamAndStudentAndStatusOrderByStartTimeDesc(exam, student, ExamAttempt.Status.DOING)
                .filter(a -> !examSessionService.finalizeIfExpired(a));

        if (doing.isEmpty()) {
            String error = checkCanStart(exam, student);
            if (error != null) {
                ra.addFlashAttribute("warningMessage", error);
                return "redirect:/student/exams";
            }
        }

        model.addAttribute("exam", exam);
        model.addAttribute("student", student);
        model.addAttribute("usedAttempts", attemptRepo.countUsedAttempts(exam, student));
        model.addAttribute("resumeAttempt", doing.orElse(null));
        model.addAttribute("needCode", exam.hasAccessCode() && !isStaff(student));
        return "student/exam-identify";
    }

    /** Giữ đường dẫn cũ: chuyển về trang báo danh. */
    @GetMapping("/exams/{id}/take")
    public String legacyTake(@PathVariable Long id) {
        return "redirect:/student/exams/" + id + "/identify";
    }

    @PostMapping("/exams/{id}/start")
    @Transactional
    public String startExam(@PathVariable Long id,
                            @RequestParam(required = false) String accessCode,
                            @RequestParam(defaultValue = "false") boolean agree,
                            HttpSession session, HttpServletRequest request, RedirectAttributes ra) {
        User student = currentUser(session);
        Exam exam = examRepo.findById(id).orElseThrow();

        Optional<ExamAttempt> doing = attemptRepo
                .findFirstByExamAndStudentAndStatusOrderByStartTimeDesc(exam, student, ExamAttempt.Status.DOING)
                .filter(a -> !examSessionService.finalizeIfExpired(a));
        if (doing.isPresent()) {
            return "redirect:/student/attempts/" + doing.get().getId() + "/take";
        }

        String error = checkCanStart(exam, student);
        if (error != null) {
            ra.addFlashAttribute("warningMessage", error);
            return "redirect:/student/exams";
        }
        if (exam.hasAccessCode() && !isStaff(student)
                && (accessCode == null || !exam.getAccessCode().trim().equalsIgnoreCase(accessCode.trim()))) {
            ra.addFlashAttribute("errorMessage", "Mã vào thi không đúng.");
            return "redirect:/student/exams/" + id + "/identify";
        }
        if (exam.isStrict() && !agree) {
            ra.addFlashAttribute("errorMessage", "Bạn cần đồng ý với quy chế thi trước khi bắt đầu.");
            return "redirect:/student/exams/" + id + "/identify";
        }

        ExamAttempt attempt = examSessionService.startAttempt(exam, student,
                clientIp(request), request.getHeader("User-Agent"));
        return "redirect:/student/attempts/" + attempt.getId() + "/take";
    }

    // ==================== LÀM BÀI ====================

    @GetMapping("/attempts/{attemptId}/take")
    @Transactional
    public String takeExam(@PathVariable Long attemptId, HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElseThrow();
        if (!attempt.getStudent().getId().equals(student.getId())) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền truy cập bài làm này.");
            return "redirect:/student/exams";
        }
        if (attempt.getStatus() != ExamAttempt.Status.DOING || examSessionService.finalizeIfExpired(attempt)) {
            return "redirect:/student/attempts/" + attemptId + "/result";
        }

        // Mỗi lần mở trang làm bài cấp mã phiên mới: tab/thiết bị cũ sẽ bị khóa.
        boolean reopened = attempt.getLastSavedAt() != null || attempt.getDraftAnswers() != null;
        attempt.setSessionToken(UUID.randomUUID().toString());
        if (reopened) {
            attempt.getCheatLogs().add(CheatLog.builder().attempt(attempt).eventType("MULTI_TAB")
                    .detail("Mở lại trang làm bài (tải lại trang, tab hoặc thiết bị khác)").build());
        }
        attemptRepo.save(attempt);

        List<Question> questions = examSessionService.orderedQuestions(attempt);
        model.addAttribute("exam", attempt.getExam());
        model.addAttribute("attempt", attempt);
        model.addAttribute("student", student);
        model.addAttribute("questions", questions);
        model.addAttribute("optionsMap", examSessionService.orderedOptions(attempt, questions));
        model.addAttribute("remainingSeconds", examSessionService.remainingSeconds(attempt));
        model.addAttribute("cheatLimit", attempt.getExam().getCheatLimit());
        return "student/take-exam";
    }

    @PostMapping("/attempts/{attemptId}/submit")
    @Transactional
    public String submitExam(@PathVariable Long attemptId,
                             @RequestParam(required = false) String sessionToken,
                             @RequestParam(required = false) String auto,
                             HttpSession session, HttpServletRequest request, RedirectAttributes ra) {
        User student = currentUser(session);
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElseThrow();
        if (!attempt.getStudent().getId().equals(student.getId())) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền nộp bài làm này.");
            return "redirect:/student/exams";
        }
        if (attempt.getStatus() != ExamAttempt.Status.DOING) {
            return "redirect:/student/attempts/" + attemptId + "/result";
        }
        if (attempt.getSessionToken() != null && !attempt.getSessionToken().equals(sessionToken)) {
            ra.addFlashAttribute("errorMessage", "Bài thi đang được mở ở một tab hoặc thiết bị khác. Hãy nộp bài từ cửa sổ đang làm.");
            return "redirect:/student/exams";
        }

        if (examSessionService.isExpired(attempt, ExamSessionService.GRACE_SECONDS)) {
            // Nộp quá giờ: chỉ chấm phần đã được tự lưu trước khi hết giờ
            examSessionService.grade(attempt, ExamSessionService.parseForm(attempt.getDraftAnswers()), "TIMEOUT");
            ra.addFlashAttribute("warningMessage", "Bài nộp sau khi hết giờ, hệ thống chấm theo bản tự lưu gần nhất.");
        } else {
            String reason = "NORMAL";
            int limit = attempt.getExam().getCheatLimit();
            if ("cheat".equals(auto) || (limit > 0 && attempt.getCheatWarningCount() >= limit)) reason = "CHEAT";
            else if ("timeout".equals(auto)) reason = "TIMEOUT";
            examSessionService.grade(attempt, ExamSessionService.fromRequest(request.getParameterMap()), reason);
            ra.addFlashAttribute("successMessage", switch (reason) {
                case "CHEAT" -> "Bài làm đã bị thu do vi phạm quy chế thi quá số lần cho phép.";
                case "TIMEOUT" -> "Hết giờ! Hệ thống đã tự động nộp bài.";
                default -> "Đã nộp bài thành công!";
            });
        }
        return "redirect:/student/attempts/" + attemptId + "/result";
    }

    @GetMapping("/attempts/{attemptId}/result")
    @Transactional
    public String examResult(@PathVariable Long attemptId, HttpSession session, Model model, RedirectAttributes ra) {
        User user = currentUser(session);
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElseThrow();
        if (!attempt.getStudent().getId().equals(user.getId()) && !isStaff(user)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xem bài làm này.");
            return "redirect:/student/exams";
        }
        examSessionService.finalizeIfExpired(attempt);
        if (attempt.getStatus() == ExamAttempt.Status.DOING) {
            return "redirect:/student/attempts/" + attemptId + "/take";
        }
        Exam exam = attempt.getExam();
        // Không lộ đáp án khi kỳ thi còn mở hoặc học sinh còn lượt làm lại
        boolean canSeeAnswers = attempt.isPracticeAttempt() && exam.isShowResults()
                || examSessionService.canRevealAnswers(exam, user);
        boolean examStillRunning = exam.getEndAt() != null && LocalDateTime.now().isBefore(exam.getEndAt());

        model.addAttribute("attempt", attempt);
        model.addAttribute("exam", exam);
        model.addAttribute("canSeeAnswers", canSeeAnswers);
        model.addAttribute("answersHiddenUntil", !canSeeAnswers && exam.isShowResults() && examStillRunning ? exam.getEndAt() : null);
        model.addAttribute("answersHiddenForRetry", !canSeeAnswers && exam.isShowResults() && !examStillRunning);
        model.addAttribute("correctCount", attempt.getAnswers().stream()
                .filter(a -> a.getQuestion().getScore() > 0 && a.getAchievedScore() >= a.getQuestion().getScore()).count());
        return "student/exam-result";
    }

    // ==================== ÔN LUYỆN TRỰC TUYẾN ====================

    @GetMapping("/practice/{examId}")
    @Transactional(readOnly = true)
    public String practice(@PathVariable Long examId,
                           @RequestParam(required = false) Integer count,
                           @RequestParam(defaultValue = "false") boolean shuffle,
                           HttpSession session, Model model, RedirectAttributes ra) {
        User user = currentUser(session);
        Exam exam = examRepo.findById(examId).orElseThrow();
        if (!isStaff(user) && (exam.getType() != Exam.ExamType.PRACTICE || exam.getStatus() != Exam.Status.PUBLISHED)) {
            ra.addFlashAttribute("warningMessage", "Chế độ ôn luyện từng câu chỉ dành cho đề ôn luyện đang mở.");
            return "redirect:/student/exams";
        }
        List<Question> questions = new ArrayList<>(exam.getQuestions());
        if (shuffle || exam.isShuffleQuestions()) Collections.shuffle(questions);
        if (count != null && count > 0 && count < questions.size()) questions = questions.subList(0, count);

        model.addAttribute("title", exam.getTitle());
        model.addAttribute("exam", exam);
        model.addAttribute("mode", "EXAM");
        model.addAttribute("questions", questions);
        model.addAttribute("optionsMap", shuffledOptions(questions, exam.isShuffleAnswers()));
        model.addAttribute("totalQuestions", exam.getQuestions().size());
        return "student/practice";
    }

    /** Ôn lại các câu trắc nghiệm đã làm sai ở những lần thi / ôn trước. */
    @GetMapping("/practice/mistakes")
    @Transactional(readOnly = true)
    public String practiceMistakes(HttpSession session, Model model, RedirectAttributes ra) {
        User student = currentUser(session);
        Map<Long, Question> unique = mistakeQuestions(student);
        if (unique.isEmpty()) {
            ra.addFlashAttribute("successMessage", "Tuyệt vời! Bạn chưa có câu nào làm sai cần ôn lại.");
            return "redirect:/student/exams";
        }
        List<Question> questions = new ArrayList<>(unique.values());
        Collections.shuffle(questions);
        model.addAttribute("title", "Ôn lại câu đã làm sai");
        model.addAttribute("exam", null);
        model.addAttribute("mode", "MISTAKES");
        model.addAttribute("questions", questions);
        model.addAttribute("optionsMap", shuffledOptions(questions, true));
        model.addAttribute("totalQuestions", questions.size());
        return "student/practice";
    }

    /** Lưu kết quả một phiên ôn luyện để học sinh theo dõi tiến bộ (không tính vào số lượt thi). */
    @PostMapping("/practice/{examId}/finish")
    @Transactional
    public String finishPractice(@PathVariable Long examId,
                                 @RequestParam(defaultValue = "0") long elapsedSeconds,
                                 HttpSession session, HttpServletRequest request, RedirectAttributes ra) {
        User student = currentUser(session);
        Exam exam = examRepo.findById(examId).orElseThrow();
        if (!isStaff(student) && exam.getType() != Exam.ExamType.PRACTICE) {
            return "redirect:/student/exams";
        }
        Map<String, List<String>> params = ExamSessionService.fromRequest(request.getParameterMap());
        // Chỉ tính điểm trên những câu có trong phiên ôn luyện
        List<Question> answered = exam.getQuestions().stream()
                .filter(q -> params.containsKey("asked_" + q.getId())).toList();
        double max = answered.stream().mapToDouble(Question::getScore).sum();

        LocalDateTime now = LocalDateTime.now();
        ExamAttempt attempt = attemptRepo.save(ExamAttempt.builder()
                .exam(exam)
                .student(student)
                .startTime(now.minusSeconds(Math.max(0, Math.min(elapsedSeconds, 24 * 3600))))
                .maxPossibleScore(max > 0 ? max : 10.0)
                .status(ExamAttempt.Status.DOING)
                .practice(true)
                .build());
        examSessionService.grade(attempt, params, "PRACTICE");
        // Bỏ các câu không nằm trong phiên (khi luyện ngẫu nhiên N câu)
        attempt.getAnswers().removeIf(a -> !params.containsKey("asked_" + a.getQuestion().getId()));
        attemptRepo.save(attempt);
        ra.addFlashAttribute("successMessage", "Đã lưu kết quả ôn luyện.");
        return "redirect:/student/attempts/" + attempt.getId() + "/result";
    }

    /** Các câu trắc nghiệm học sinh từng làm sai và đã được phép xem đáp án (tối đa 50 câu). */
    private Map<Long, Question> mistakeQuestions(User student) {
        Map<Long, Boolean> revealCache = new HashMap<>();
        Map<Long, Question> unique = new LinkedHashMap<>();
        for (AttemptAnswer a : answerRepo.findWrongAnswers(student)) {
            Question q = a.getQuestion();
            Exam e = q.getExam();
            boolean allowed = revealCache.computeIfAbsent(e.getId(), k -> examSessionService.canRevealAnswers(e, student));
            if (allowed && !q.getOptions().isEmpty()) unique.putIfAbsent(q.getId(), q);
            if (unique.size() >= 50) break;
        }
        return unique;
    }

    private Map<Long, List<QuestionOption>> shuffledOptions(List<Question> questions, boolean shuffle) {
        Map<Long, List<QuestionOption>> map = new HashMap<>();
        for (Question q : questions) {
            List<QuestionOption> opts = new ArrayList<>(q.getOptions());
            if (shuffle) Collections.shuffle(opts);
            map.put(q.getId(), opts);
        }
        return map;
    }

    static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) return xff.split(",")[0].trim();
        return request.getRemoteAddr();
    }
}
