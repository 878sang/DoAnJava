package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.ExamSessionService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * API cho trang làm bài: tự lưu bài làm, ghi nhận vi phạm (chống gian lận) và chấm nhanh khi ôn luyện.
 */
@RestController
@RequestMapping("/api/student")
@RequiredArgsConstructor
public class StudentExamApiController {

    /** Các hành vi được ghi nhật ký nhưng không tính là vi phạm. */
    private static final Set<String> INFO_ONLY = Set.of("MULTI_TAB");
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "TAB_HIDDEN", "WINDOW_BLUR", "EXIT_FULLSCREEN", "COPY", "PASTE",
            "RIGHT_CLICK", "DEVTOOLS", "PRINT_SCREEN");
    private static final int MAX_DRAFT_LENGTH = 100_000;

    private final UserRepository userRepo;
    private final ExamAttemptRepository attemptRepo;
    private final QuestionRepository questionRepo;
    private final AttemptAnswerRepository answerRepo;
    private final ExamSessionService examSessionService;

    private User currentUser(HttpSession session) {
        Object id = session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return id instanceof Long uid ? userRepo.findById(uid).orElse(null) : null;
    }

    /** Kiểm tra quyền + trạng thái lượt làm. Trả về phản hồi lỗi, hoặc null nếu hợp lệ. */
    private ResponseEntity<?> validate(ExamAttempt attempt, User user, String token) {
        if (attempt == null) return ResponseEntity.notFound().build();
        if (user == null || !attempt.getStudent().getId().equals(user.getId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "forbidden"));
        }
        if (attempt.getStatus() != ExamAttempt.Status.DOING || examSessionService.finalizeIfExpired(attempt)) {
            return ResponseEntity.status(HttpStatus.GONE).body(Map.of("error", "submitted",
                    "redirect", "/student/attempts/" + attempt.getId() + "/result"));
        }
        if (attempt.getSessionToken() != null && !attempt.getSessionToken().equals(token)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "other_session",
                    "message", "Bài thi đã được mở ở tab hoặc thiết bị khác. Cửa sổ này đã bị khóa."));
        }
        return null;
    }

    private void storeDraft(ExamAttempt attempt, String answers) {
        if (answers == null) return;
        attempt.setDraftAnswers(answers.length() > MAX_DRAFT_LENGTH ? answers.substring(0, MAX_DRAFT_LENGTH) : answers);
        attempt.setLastSavedAt(LocalDateTime.now());
    }

    /** Tự lưu bài làm định kỳ; trả về số giây còn lại theo đồng hồ máy chủ. */
    @PostMapping("/attempts/{attemptId}/autosave")
    @Transactional
    public ResponseEntity<?> autosave(@PathVariable Long attemptId,
                                      @RequestParam(required = false) String token,
                                      @RequestParam(required = false) String answers,
                                      HttpSession session) {
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElse(null);
        ResponseEntity<?> err = validate(attempt, currentUser(session), token);
        if (err != null) return err;
        storeDraft(attempt, answers);
        attemptRepo.save(attempt);
        return ResponseEntity.ok(Map.of(
                "saved", true,
                "remainingSeconds", examSessionService.remainingSeconds(attempt),
                "warnings", attempt.getCheatWarningCount()));
    }

    /** Ghi nhận một hành vi vi phạm; tự thu bài khi vượt quá số lần cho phép. */
    @PostMapping("/attempts/{attemptId}/cheat")
    @Transactional
    public ResponseEntity<?> recordCheat(@PathVariable Long attemptId,
                                         @RequestParam(required = false) String token,
                                         @RequestParam(defaultValue = "TAB_HIDDEN") String type,
                                         @RequestParam(required = false) String detail,
                                         @RequestParam(required = false) String answers,
                                         HttpSession session) {
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElse(null);
        ResponseEntity<?> err = validate(attempt, currentUser(session), token);
        if (err != null) return err;
        if (!ALLOWED_TYPES.contains(type) && !INFO_ONLY.contains(type)) type = "TAB_HIDDEN";

        storeDraft(attempt, answers);

        // Bỏ qua sự kiện trùng lặp liên tiếp (vd. blur + visibilitychange cùng lúc)
        List<CheatLog> logs = attempt.getCheatLogs();
        CheatLog last = logs.isEmpty() ? null : logs.get(logs.size() - 1);
        boolean duplicate = last != null && !INFO_ONLY.contains(last.getEventType())
                && last.getCreatedAt().isAfter(LocalDateTime.now().minusSeconds(2));

        if (!duplicate) {
            logs.add(CheatLog.builder().attempt(attempt).eventType(type)
                    .detail(detail == null ? null : detail.substring(0, Math.min(detail.length(), 500))).build());
            if (!INFO_ONLY.contains(type)) attempt.setCheatWarningCount(attempt.getCheatWarningCount() + 1);
        }

        int limit = attempt.getExam().getCheatLimit();
        boolean autoSubmitted = false;
        if (limit > 0 && attempt.getCheatWarningCount() >= limit) {
            examSessionService.grade(attempt, ExamSessionService.parseForm(attempt.getDraftAnswers()), "CHEAT");
            autoSubmitted = true;
        } else {
            attemptRepo.save(attempt);
        }

        Map<String, Object> body = new HashMap<>();
        body.put("warnings", attempt.getCheatWarningCount());
        body.put("limit", limit);
        body.put("autoSubmitted", autoSubmitted);
        if (autoSubmitted) body.put("redirect", "/student/attempts/" + attempt.getId() + "/result");
        return ResponseEntity.ok(body);
    }

    /** Ôn luyện: chấm ngay một câu và trả về đáp án đúng + lời giải. */
    @PostMapping("/practice/check")
    @Transactional(readOnly = true)
    public ResponseEntity<?> checkPractice(@RequestParam Long questionId,
                                           @RequestParam(required = false) List<Long> selected,
                                           HttpSession session) {
        User user = currentUser(session);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        Question q = questionRepo.findById(questionId).orElse(null);
        if (q == null) return ResponseEntity.notFound().build();

        Exam exam = q.getExam();
        boolean staff = user.getRole() == User.Role.TEACHER || user.getRole() == User.Role.ADMIN;
        boolean practiceExam = exam.getType() == Exam.ExamType.PRACTICE && exam.getStatus() == Exam.Status.PUBLISHED;
        boolean reviewOwnMistake = answerRepo.existsByAttemptStudentAndQuestionAndAttemptStatus(user, q, ExamAttempt.Status.GRADED)
                && examSessionService.canRevealAnswers(exam, user);
        if (!staff && !practiceExam && !reviewOwnMistake) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Không thể xem đáp án câu hỏi này."));
        }

        List<Long> sel = selected == null ? List.of() : selected;
        List<Long> correctIds = q.getOptions().stream().filter(QuestionOption::isCorrect).map(QuestionOption::getId).toList();
        return ResponseEntity.ok(Map.of(
                "correct", ExamSessionService.isCorrect(q, sel),
                "correctIds", correctIds,
                "explanation", q.getExplanation() == null ? "" : q.getExplanation()));
    }
}
