package com.doan.service;

import com.doan.entity.*;
import com.doan.repository.ExamAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Quản lý một lượt làm bài: tráo đề cố định theo lượt, hạn nộp phía máy chủ,
 * chấm điểm (từ form nộp hoặc từ bài tự lưu) và thu bài tự động.
 */
@Service
@RequiredArgsConstructor
public class ExamSessionService {

    /** Số giây cho phép nộp trễ do độ trễ mạng. */
    public static final int GRACE_SECONDS = 30;

    private final ExamAttemptRepository attemptRepo;

    // ---------------------------------------------------------------- tạo lượt

    public ExamAttempt startAttempt(Exam exam, User student, String ip, String userAgent) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deadline = now.plusMinutes(Math.max(1, exam.getDuration()));
        if (exam.getEndAt() != null && exam.getEndAt().isBefore(deadline)) {
            deadline = exam.getEndAt();
        }

        List<Question> questions = new ArrayList<>(exam.getQuestions());
        if (exam.isShuffleQuestions()) Collections.shuffle(questions);

        StringBuilder optOrder = new StringBuilder();
        for (Question q : questions) {
            List<QuestionOption> opts = new ArrayList<>(q.getOptions());
            if (exam.isShuffleAnswers()) Collections.shuffle(opts);
            if (optOrder.length() > 0) optOrder.append(';');
            optOrder.append(q.getId()).append(':')
                    .append(opts.stream().map(o -> String.valueOf(o.getId())).collect(Collectors.joining(",")));
        }

        double maxPossible = exam.getQuestions().stream().mapToDouble(Question::getScore).sum();
        return attemptRepo.save(ExamAttempt.builder()
                .exam(exam)
                .student(student)
                .startTime(now)
                .deadline(deadline)
                .maxPossibleScore(maxPossible > 0 ? maxPossible : 10.0)
                .status(ExamAttempt.Status.DOING)
                .questionOrder(questions.stream().map(q -> String.valueOf(q.getId())).collect(Collectors.joining(",")))
                .optionOrder(optOrder.toString())
                .sessionToken(UUID.randomUUID().toString())
                .ipAddress(truncate(ip, 64))
                .userAgent(truncate(userAgent, 300))
                .practice(false)
                .build());
    }

    /** Danh sách câu hỏi theo đúng thứ tự đã tráo của lượt làm bài. */
    public List<Question> orderedQuestions(ExamAttempt attempt) {
        List<Question> all = attempt.getExam().getQuestions();
        if (attempt.getQuestionOrder() == null || attempt.getQuestionOrder().isBlank()) return new ArrayList<>(all);
        Map<Long, Question> byId = all.stream().collect(Collectors.toMap(Question::getId, q -> q));
        List<Question> result = new ArrayList<>();
        for (String idStr : attempt.getQuestionOrder().split(",")) {
            Question q = byId.remove(parseLong(idStr));
            if (q != null) result.add(q);
        }
        result.addAll(byId.values()); // câu được thêm sau khi bắt đầu
        return result;
    }

    public Map<Long, List<QuestionOption>> orderedOptions(ExamAttempt attempt, List<Question> questions) {
        Map<Long, List<Long>> order = new HashMap<>();
        if (attempt.getOptionOrder() != null) {
            for (String part : attempt.getOptionOrder().split(";")) {
                int idx = part.indexOf(':');
                if (idx <= 0) continue;
                List<Long> ids = new ArrayList<>();
                for (String s : part.substring(idx + 1).split(",")) {
                    Long id = parseLong(s);
                    if (id != null) ids.add(id);
                }
                Long qid = parseLong(part.substring(0, idx));
                if (qid != null) order.put(qid, ids);
            }
        }
        Map<Long, List<QuestionOption>> result = new HashMap<>();
        for (Question q : questions) {
            List<QuestionOption> opts = new ArrayList<>(q.getOptions());
            List<Long> ids = order.get(q.getId());
            if (ids != null) {
                opts.sort(Comparator.comparingInt(o -> {
                    int i = ids.indexOf(o.getId());
                    return i < 0 ? Integer.MAX_VALUE : i;
                }));
            }
            result.put(q.getId(), opts);
        }
        return result;
    }

    // ---------------------------------------------------------------- thời gian

    public LocalDateTime effectiveDeadline(ExamAttempt attempt) {
        if (attempt.getDeadline() != null) return attempt.getDeadline();
        return attempt.getStartTime().plusMinutes(Math.max(1, attempt.getExam().getDuration()));
    }

    public long remainingSeconds(ExamAttempt attempt) {
        long s = java.time.Duration.between(LocalDateTime.now(), effectiveDeadline(attempt)).getSeconds();
        return Math.max(0, s);
    }

    public boolean isExpired(ExamAttempt attempt, int graceSeconds) {
        return LocalDateTime.now().isAfter(effectiveDeadline(attempt).plusSeconds(graceSeconds));
    }

    /** Nếu lượt đang làm đã quá giờ: tự thu bài từ bản tự lưu gần nhất. */
    public boolean finalizeIfExpired(ExamAttempt attempt) {
        if (attempt.getStatus() == ExamAttempt.Status.DOING && isExpired(attempt, GRACE_SECONDS)) {
            grade(attempt, parseForm(attempt.getDraftAnswers()), "TIMEOUT");
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- chấm điểm

    public void grade(ExamAttempt attempt, Map<String, List<String>> params, String reason) {
        if (attempt.getStatus() != ExamAttempt.Status.DOING) return;
        double totalScore = 0.0;
        attempt.getAnswers().clear();

        for (Question q : attempt.getExam().getQuestions()) {
            AttemptAnswer ans = AttemptAnswer.builder().attempt(attempt).question(q).build();
            List<String> vals = params.getOrDefault("q_" + q.getId(), List.of()).stream()
                    .filter(v -> v != null && !v.isBlank()).toList();

            if (q.getQuestionType() == Question.QuestionType.SINGLE_CHOICE) {
                if (!vals.isEmpty()) {
                    Long optId = parseLong(vals.get(0));
                    QuestionOption chosen = q.getOptions().stream()
                            .filter(o -> o.getId().equals(optId)).findFirst().orElse(null);
                    ans.setSelectedOption(chosen);
                    if (chosen != null && chosen.isCorrect()) {
                        ans.setAchievedScore(q.getScore());
                        totalScore += q.getScore();
                    }
                }
            } else if (q.getQuestionType() == Question.QuestionType.MULTI_CHOICE) {
                Set<Long> validIds = q.getOptions().stream().map(QuestionOption::getId).collect(Collectors.toSet());
                Set<Long> selected = vals.stream().map(ExamSessionService::parseLong)
                        .filter(Objects::nonNull).filter(validIds::contains).collect(Collectors.toCollection(TreeSet::new));
                if (!selected.isEmpty()) {
                    ans.setSelectedOptionIds(selected.stream().map(String::valueOf).collect(Collectors.joining(",")));
                    Set<Long> correct = q.getOptions().stream().filter(QuestionOption::isCorrect)
                            .map(QuestionOption::getId).collect(Collectors.toSet());
                    if (selected.equals(correct)) {
                        ans.setAchievedScore(q.getScore());
                        totalScore += q.getScore();
                    }
                }
            } else {
                ans.setTextAnswer(vals.isEmpty() ? null : vals.get(0));
            }
            attempt.getAnswers().add(ans);
        }

        attempt.setTotalScore(Math.round(totalScore * 100.0) / 100.0);
        attempt.setSubmitTime(LocalDateTime.now());
        attempt.setSubmitReason(reason);
        attempt.setStatus(ExamAttempt.Status.GRADED);
        attempt.setSessionToken(null);
        attemptRepo.save(attempt);
    }

    /** Đúng/sai cho một câu trắc nghiệm theo danh sách ID đáp án đã chọn. */
    public static boolean isCorrect(Question q, Collection<Long> selectedIds) {
        Set<Long> correct = q.getOptions().stream().filter(QuestionOption::isCorrect)
                .map(QuestionOption::getId).collect(Collectors.toSet());
        return !correct.isEmpty() && correct.equals(new HashSet<>(selectedIds));
    }

    // ---------------------------------------------------------------- công bố đáp án

    /**
     * Học sinh có được xem đáp án / lời giải của đề này không.
     * Đề kiểm tra chỉ công bố khi: giáo viên cho phép, kỳ thi đã đóng (nếu có giờ đóng),
     * học sinh không còn lượt đang làm và đã dùng hết lượt (hoặc đề đã đóng).
     */
    public boolean canRevealAnswers(Exam exam, User user) {
        if (user.getRole() == User.Role.TEACHER || user.getRole() == User.Role.ADMIN) return true;
        if (!exam.isShowResults()) return false;
        if (exam.getType() == Exam.ExamType.PRACTICE) return true;
        LocalDateTime now = LocalDateTime.now();
        if (exam.getEndAt() != null && now.isBefore(exam.getEndAt())) return false;
        if (attemptRepo.findFirstByExamAndStudentAndStatusOrderByStartTimeDesc(exam, user, ExamAttempt.Status.DOING).isPresent()) {
            return false;
        }
        boolean stillOpen = exam.getStatus() == Exam.Status.PUBLISHED && !exam.isEndedAt(now);
        return !(stillOpen && attemptRepo.countUsedAttempts(exam, user) < exam.getMaxAttempts());
    }

    // ---------------------------------------------------------------- tiện ích

    public static Map<String, List<String>> fromRequest(Map<String, String[]> parameterMap) {
        Map<String, List<String>> map = new HashMap<>();
        parameterMap.forEach((k, v) -> map.put(k, Arrays.asList(v)));
        return map;
    }

    /** Giải mã chuỗi dạng "q_1=5&q_2=7&q_2=8". */
    public static Map<String, List<String>> parseForm(String encoded) {
        Map<String, List<String>> map = new HashMap<>();
        if (encoded == null || encoded.isBlank()) return map;
        for (String pair : encoded.split("&")) {
            if (pair.isEmpty()) continue;
            int idx = pair.indexOf('=');
            String key = decode(idx >= 0 ? pair.substring(0, idx) : pair);
            String val = idx >= 0 ? decode(pair.substring(idx + 1)) : "";
            map.computeIfAbsent(key, k -> new ArrayList<>()).add(val);
        }
        return map;
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }

    public static Long parseLong(String s) {
        if (s == null) return null;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
