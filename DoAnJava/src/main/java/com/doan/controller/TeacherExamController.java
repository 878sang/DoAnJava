package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.ExamSessionService;
import com.doan.service.ExamTextImportService;
import com.doan.service.WordExamImportService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Giáo viên: quản lý đề thi / đề ôn luyện, ngân hàng câu hỏi, nhập đề từ Word,
 * thống kê kết quả và nhật ký chống gian lận.
 */
@Controller
@RequestMapping("/teacher")
@RequiredArgsConstructor
public class TeacherExamController {

    private static final String DT = "yyyy-MM-dd'T'HH:mm";

    private final UserRepository userRepo;
    private final SchoolClassRepository classRepo;
    private final ExamRepository examRepo;
    private final QuestionRepository questionRepo;
    private final QuestionOptionRepository optionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final AttemptAnswerRepository answerRepo;
    private final CheatLogRepository cheatLogRepo;
    private final ExamTextImportService examTextImportService;
    private final WordExamImportService wordImportService;
    private final ExamSessionService examSessionService;

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }

    // ==================== DANH SÁCH & TẠO ĐỀ ====================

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
                             @RequestParam(defaultValue = "false") boolean showResults,
                             @RequestParam(defaultValue = "false") boolean shuffleQuestions,
                             @RequestParam(defaultValue = "false") boolean shuffleAnswers,
                             @RequestParam(defaultValue = "false") boolean requireFullscreen,
                             @RequestParam(defaultValue = "0") int maxCheatWarnings,
                             @RequestParam(required = false) String accessCode,
                             @RequestParam(required = false) @DateTimeFormat(pattern = DT) LocalDateTime startAt,
                             @RequestParam(required = false) @DateTimeFormat(pattern = DT) LocalDateTime endAt,
                             @RequestParam(required = false) MultipartFile wordFile,
                             @RequestParam(defaultValue = "1.0") double scorePerQuestion,
                             HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        if (startAt != null && endAt != null && !endAt.isAfter(startAt)) {
            ra.addFlashAttribute("errorMessage", "Giờ đóng đề phải sau giờ mở đề.");
            return "redirect:/teacher/exams";
        }
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        Exam exam = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .type(Exam.ExamType.valueOf(type))
                .duration(Math.max(1, duration))
                .maxAttempts(Math.max(1, maxAttempts))
                .strict(strict)
                .showResults(showResults)
                .shuffleQuestions(shuffleQuestions)
                .shuffleAnswers(shuffleAnswers)
                .requireFullscreen(requireFullscreen)
                .maxCheatWarnings(Math.max(0, maxCheatWarnings))
                .accessCode(blankToNull(accessCode))
                .startAt(startAt)
                .endAt(endAt)
                .status(Exam.Status.PUBLISHED)
                .build());

        String msg = "Đã tạo đề mới. Bạn có thể thêm từng câu, dán văn bản hoặc nhập file Word.";
        if (wordFile != null && !wordFile.isEmpty()) {
            try {
                String text = wordImportService.extractText(wordFile);
                List<Question> parsed = examTextImportService.parseQuestions(text, exam, scorePerQuestion);
                questionRepo.saveAll(parsed);
                msg = "Đã tạo đề và nhập " + parsed.size() + " câu hỏi từ file \"" + wordFile.getOriginalFilename() + "\". Hãy kiểm tra lại đáp án.";
            } catch (IllegalArgumentException | IOException e) {
                ra.addFlashAttribute("errorMessage", "Đã tạo đề nhưng không đọc được file Word: " + e.getMessage());
                return "redirect:/teacher/exams/" + exam.getId();
            }
        }
        ra.addFlashAttribute("successMessage", msg);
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
                .requireFullscreen(src.getRequireFullscreen())
                .maxCheatWarnings(src.getMaxCheatWarnings())
                .accessCode(src.getAccessCode())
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
        ra.addFlashAttribute("successMessage", "Đã nhân bản đề thi (bản sao ở trạng thái Nháp).");
        return "redirect:/teacher/exams/" + copy.getId();
    }

    // ==================== CHI TIẾT, CẤU HÌNH & THỐNG KÊ ====================

    @GetMapping("/exams/{id}")
    @Transactional
    public String examDetail(@PathVariable Long id, Model model) {
        Exam exam = examRepo.findById(id).orElseThrow();
        List<ExamAttempt> attempts = attemptRepo.findByExamOrderByStartTimeDesc(exam);
        // Thu bài các lượt đã quá giờ nhưng học sinh chưa nộp (mất mạng, tắt trình duyệt...)
        attempts.forEach(examSessionService::finalizeIfExpired);

        List<ExamAttempt> graded = attempts.stream()
                .filter(a -> a.getStatus() == ExamAttempt.Status.GRADED && !a.isPracticeAttempt())
                .toList();
        DoubleSummaryStatistics st = graded.stream().mapToDouble(ExamAttempt::getScoreOn10).summaryStatistics();
        long passCount = graded.stream().filter(a -> a.getScoreOn10() >= 5.0).count();
        long[] distribution = new long[5]; // 0-2, 2-4, 4-6, 6-8, 8-10
        graded.forEach(a -> distribution[(int) Math.min(4, Math.floor(a.getScoreOn10() / 2.0))]++);

        // Tỉ lệ trả lời đúng từng câu
        Map<Long, Long> correctCount = new HashMap<>();
        Map<Long, Long> answeredCount = new HashMap<>();
        for (ExamAttempt a : graded) {
            for (AttemptAnswer ans : a.getAnswers()) {
                Long qid = ans.getQuestion().getId();
                answeredCount.merge(qid, 1L, Long::sum);
                if (ans.getAchievedScore() >= ans.getQuestion().getScore() && ans.getQuestion().getScore() > 0) {
                    correctCount.merge(qid, 1L, Long::sum);
                }
            }
        }
        Map<Long, Integer> correctRate = new HashMap<>();
        answeredCount.forEach((qid, n) -> correctRate.put(qid, (int) Math.round(correctCount.getOrDefault(qid, 0L) * 100.0 / n)));

        long flagged = attempts.stream().filter(a -> a.getCheatWarningCount() > 0).count();

        model.addAttribute("exam", exam);
        model.addAttribute("attempts", attempts);
        model.addAttribute("gradedCount", graded.size());
        model.addAttribute("avgScore", graded.isEmpty() ? "–" : String.format("%.2f", st.getAverage()));
        model.addAttribute("maxScore", graded.isEmpty() ? "–" : String.format("%.1f", st.getMax()));
        model.addAttribute("minScore", graded.isEmpty() ? "–" : String.format("%.1f", st.getMin()));
        model.addAttribute("passRate", graded.isEmpty() ? 0 : Math.round(passCount * 100.0 / graded.size()));
        model.addAttribute("distribution", distribution);
        model.addAttribute("correctRate", correctRate);
        model.addAttribute("flaggedCount", flagged);
        model.addAttribute("totalScore", exam.getQuestions().stream().mapToDouble(Question::getScore).sum());
        return "teacher/exam-detail";
    }

    @PostMapping("/exams/{id}/update")
    public String updateExam(@PathVariable Long id,
                             @RequestParam String title,
                             @RequestParam int duration,
                             @RequestParam int maxAttempts,
                             @RequestParam String status,
                             @RequestParam(defaultValue = "EXAM") String type,
                             @RequestParam(defaultValue = "false") boolean strict,
                             @RequestParam(defaultValue = "false") boolean showResults,
                             @RequestParam(defaultValue = "false") boolean shuffleQuestions,
                             @RequestParam(defaultValue = "false") boolean shuffleAnswers,
                             @RequestParam(defaultValue = "false") boolean requireFullscreen,
                             @RequestParam(defaultValue = "0") int maxCheatWarnings,
                             @RequestParam(required = false) String accessCode,
                             @RequestParam(required = false) @DateTimeFormat(pattern = DT) LocalDateTime startAt,
                             @RequestParam(required = false) @DateTimeFormat(pattern = DT) LocalDateTime endAt,
                             RedirectAttributes ra) {
        if (startAt != null && endAt != null && !endAt.isAfter(startAt)) {
            ra.addFlashAttribute("errorMessage", "Giờ đóng đề phải sau giờ mở đề.");
            return "redirect:/teacher/exams/" + id;
        }
        Exam exam = examRepo.findById(id).orElseThrow();
        exam.setTitle(title.trim());
        exam.setDuration(Math.max(1, duration));
        exam.setMaxAttempts(Math.max(1, maxAttempts));
        exam.setStatus(Exam.Status.valueOf(status));
        exam.setType(Exam.ExamType.valueOf(type));
        exam.setStrict(strict);
        exam.setShowResults(showResults);
        exam.setShuffleQuestions(shuffleQuestions);
        exam.setShuffleAnswers(shuffleAnswers);
        exam.setRequireFullscreen(requireFullscreen);
        exam.setMaxCheatWarnings(Math.max(0, maxCheatWarnings));
        exam.setAccessCode(blankToNull(accessCode));
        exam.setStartAt(startAt);
        exam.setEndAt(endAt);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã lưu cấu hình đề thi.");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{id}/delete")
    @Transactional
    public String deleteExam(@PathVariable Long id, RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        attemptRepo.deleteAll(attemptRepo.findByExamOrderByStartTimeDesc(exam));
        examRepo.delete(exam);
        ra.addFlashAttribute("warningMessage", "Đã xóa đề thi và toàn bộ bài làm liên quan.");
        return "redirect:/teacher/exams";
    }

    // ==================== CÂU HỎI ====================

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
                .explanation(blankToNull(explanation))
                .build());
        saveOptions(q, optionContents, correctIndices);
        ra.addFlashAttribute("successMessage", "Đã thêm câu hỏi vào đề thi.");
        return "redirect:/teacher/exams/" + id + "#questions";
    }

    @PostMapping("/exams/{examId}/questions/{qId}/update")
    @Transactional
    public String updateQuestion(@PathVariable Long examId, @PathVariable Long qId,
                                 @RequestParam String content,
                                 @RequestParam(defaultValue = "SINGLE_CHOICE") String questionType,
                                 @RequestParam(defaultValue = "1.0") double score,
                                 @RequestParam(required = false) String explanation,
                                 @RequestParam(required = false) List<Long> optionIds,
                                 @RequestParam(required = false) List<String> optionContents,
                                 @RequestParam(required = false) List<Integer> correctIndices,
                                 RedirectAttributes ra) {
        Question q = questionRepo.findById(qId).orElseThrow();
        q.setContent(content.trim());
        q.setQuestionType(Question.QuestionType.valueOf(questionType));
        q.setScore(score);
        q.setExplanation(blankToNull(explanation));

        // Cập nhật đáp án tại chỗ (giữ nguyên ID để không làm hỏng bài làm cũ)
        Map<Long, QuestionOption> existing = new HashMap<>();
        q.getOptions().forEach(o -> existing.put(o.getId(), o));
        Set<Long> kept = new HashSet<>();
        if (optionContents != null) {
            for (int i = 0; i < optionContents.size(); i++) {
                String text = optionContents.get(i);
                Long oid = optionIds != null && i < optionIds.size() ? optionIds.get(i) : null;
                boolean correct = correctIndices != null && correctIndices.contains(i);
                QuestionOption opt = oid != null ? existing.get(oid) : null;
                if (text == null || text.isBlank()) continue;
                if (opt == null) {
                    opt = QuestionOption.builder().question(q).build();
                    q.getOptions().add(opt);
                }
                opt.setContent(text.trim());
                opt.setCorrect(correct);
                if (opt.getId() != null) kept.add(opt.getId());
            }
        }
        q.getOptions().removeIf(o -> o.getId() != null && !kept.contains(o.getId()));
        if (q.getQuestionType() == Question.QuestionType.TEXT) q.getOptions().clear();
        questionRepo.save(q);
        ra.addFlashAttribute("successMessage", "Đã cập nhật câu hỏi.");
        return "redirect:/teacher/exams/" + examId + "#q-" + qId;
    }

    @PostMapping("/exams/{examId}/questions/{qId}/delete")
    @Transactional
    public String deleteQuestion(@PathVariable Long examId, @PathVariable Long qId, RedirectAttributes ra) {
        Question q = questionRepo.findById(qId).orElseThrow();
        answerRepo.deleteByQuestion(q);
        questionRepo.delete(q);
        ra.addFlashAttribute("warningMessage", "Đã xóa câu hỏi.");
        return "redirect:/teacher/exams/" + examId + "#questions";
    }

    @PostMapping("/exams/{id}/questions/delete-all")
    @Transactional
    public String deleteAllQuestions(@PathVariable Long id, RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        for (Question q : new ArrayList<>(exam.getQuestions())) answerRepo.deleteByQuestion(q);
        exam.getQuestions().clear();
        examRepo.save(exam);
        ra.addFlashAttribute("warningMessage", "Đã xóa toàn bộ câu hỏi của đề.");
        return "redirect:/teacher/exams/" + id;
    }

    private void saveOptions(Question q, List<String> optionContents, List<Integer> correctIndices) {
        if (optionContents == null || q.getQuestionType() == Question.QuestionType.TEXT) return;
        for (int i = 0; i < optionContents.size(); i++) {
            String optText = optionContents.get(i);
            if (optText != null && !optText.isBlank()) {
                optionRepo.save(QuestionOption.builder()
                        .question(q)
                        .content(optText.trim())
                        .correct(correctIndices != null && correctIndices.contains(i))
                        .build());
            }
        }
    }

    // ==================== NHẬP ĐỀ: VĂN BẢN & WORD ====================

    @PostMapping("/exams/{id}/import-text")
    @Transactional
    public String importQuestionsFromText(@PathVariable Long id,
                                          @RequestParam String rawText,
                                          @RequestParam(defaultValue = "1.0") double scorePerQuestion,
                                          @RequestParam(defaultValue = "false") boolean replaceExisting,
                                          RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        List<Question> parsed = examTextImportService.parseQuestions(rawText, exam, scorePerQuestion);
        if (parsed.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Không nhận diện được câu hỏi nào. Hãy kiểm tra lại định dạng văn bản.");
            return "redirect:/teacher/exams/" + id;
        }
        if (replaceExisting) {
            for (Question q : new ArrayList<>(exam.getQuestions())) answerRepo.deleteByQuestion(q);
            exam.getQuestions().clear();
            examRepo.saveAndFlush(exam);
        }
        questionRepo.saveAll(parsed);
        ra.addFlashAttribute("successMessage", "Đã nhập tự động " + parsed.size() + " câu hỏi. Hãy kiểm tra lại đáp án đúng.");
        return "redirect:/teacher/exams/" + id + "#questions";
    }

    /** Nhập trực tiếp file Word vào đề (không qua bước xem trước). */
    @PostMapping("/exams/{id}/import-word")
    @Transactional
    public String importWord(@PathVariable Long id,
                             @RequestParam("file") MultipartFile file,
                             @RequestParam(defaultValue = "1.0") double scorePerQuestion,
                             @RequestParam(defaultValue = "false") boolean replaceExisting,
                             RedirectAttributes ra) {
        try {
            String text = wordImportService.extractText(file);
            return importQuestionsFromText(id, text, scorePerQuestion, replaceExisting, ra);
        } catch (IllegalArgumentException | IOException e) {
            ra.addFlashAttribute("errorMessage", "Không đọc được file Word: " + e.getMessage());
            return "redirect:/teacher/exams/" + id;
        }
    }

    /** Đọc file Word và trả về văn bản + bản xem trước để giáo viên kiểm tra trước khi nhập. */
    @PostMapping("/exams/word-extract")
    @ResponseBody
    public ResponseEntity<?> extractWord(@RequestParam("file") MultipartFile file,
                                         @RequestParam(defaultValue = "1.0") double scorePerQuestion) {
        try {
            String text = wordImportService.extractText(file);
            return ResponseEntity.ok(Map.of("text", text, "preview", preview(text, scorePerQuestion)));
        } catch (IllegalArgumentException | IOException e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }

    /** Phân tích thử văn bản (dùng cho khung xem trước khi dán / sửa). */
    @PostMapping("/exams/parse-preview")
    @ResponseBody
    public ResponseEntity<?> parsePreview(@RequestParam String rawText,
                                          @RequestParam(defaultValue = "1.0") double scorePerQuestion) {
        return ResponseEntity.ok(Map.of("preview", preview(rawText, scorePerQuestion)));
    }

    private List<Map<String, Object>> preview(String text, double scorePerQuestion) {
        List<Question> parsed = examTextImportService.parseQuestions(text, new Exam(), scorePerQuestion);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Question q : parsed) {
            List<Map<String, Object>> opts = new ArrayList<>();
            for (QuestionOption o : q.getOptions()) {
                opts.add(Map.of("content", o.getContent(), "correct", o.isCorrect()));
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("content", q.getContent());
            m.put("type", q.getQuestionType().name());
            m.put("score", q.getScore());
            m.put("explanation", q.getExplanation() == null ? "" : q.getExplanation());
            m.put("options", opts);
            out.add(m);
        }
        return out;
    }

    @GetMapping("/exams/word-template")
    public ResponseEntity<byte[]> wordTemplate() throws IOException {
        byte[] data = wordImportService.buildTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("mau-de-thi.docx", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .body(data);
    }

    // ==================== BÀI LÀM, NHẬT KÝ GIAN LẬN & XUẤT ĐIỂM ====================

    @GetMapping("/attempts/{id}")
    @Transactional
    public String attemptDetail(@PathVariable Long id, Model model) {
        ExamAttempt attempt = attemptRepo.findById(id).orElseThrow();
        examSessionService.finalizeIfExpired(attempt);
        model.addAttribute("attempt", attempt);
        model.addAttribute("exam", attempt.getExam());
        model.addAttribute("logs", cheatLogRepo.findByAttemptOrderByCreatedAtAsc(attempt));
        return "teacher/attempt-detail";
    }

    /** Giáo viên thu bài ngay một lượt đang làm (vd. phát hiện gian lận tại phòng thi). */
    @PostMapping("/attempts/{id}/force-submit")
    @Transactional
    public String forceSubmit(@PathVariable Long id, RedirectAttributes ra) {
        ExamAttempt attempt = attemptRepo.findById(id).orElseThrow();
        if (attempt.getStatus() == ExamAttempt.Status.DOING) {
            examSessionService.grade(attempt, ExamSessionService.parseForm(attempt.getDraftAnswers()), "TEACHER");
            ra.addFlashAttribute("successMessage", "Đã thu bài của " + attempt.getStudent().getFullName() + ".");
        }
        return "redirect:/teacher/exams/" + attempt.getExam().getId() + "#attempts";
    }

    /** Hủy một lượt làm bài để học sinh được làm lại. */
    @PostMapping("/attempts/{id}/delete")
    @Transactional
    public String deleteAttempt(@PathVariable Long id, RedirectAttributes ra) {
        ExamAttempt attempt = attemptRepo.findById(id).orElseThrow();
        Long examId = attempt.getExam().getId();
        attemptRepo.delete(attempt);
        ra.addFlashAttribute("warningMessage", "Đã hủy lượt làm bài, học sinh có thể làm lại.");
        return "redirect:/teacher/exams/" + examId + "#attempts";
    }

    @GetMapping("/exams/{id}/export")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportCsv(@PathVariable Long id) {
        Exam exam = examRepo.findById(id).orElseThrow();
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        StringBuilder sb = new StringBuilder("\uFEFF"); // BOM để Excel đọc đúng tiếng Việt
        sb.append("STT,Mã HS,Họ tên,Bắt đầu,Nộp bài,Thời gian làm (phút),Điểm,Điểm tối đa,Điểm hệ 10,Số lần vi phạm,Hình thức nộp,Trạng thái,Địa chỉ IP\n");
        int i = 1;
        for (ExamAttempt a : attemptRepo.findByExamOrderByStartTimeDesc(exam)) {
            sb.append(i++).append(',')
              .append("HS-").append(a.getStudent().getId()).append(',')
              .append(csv(a.getStudent().getFullName())).append(',')
              .append(a.getStartTime() == null ? "" : a.getStartTime().format(f)).append(',')
              .append(a.getSubmitTime() == null ? "" : a.getSubmitTime().format(f)).append(',')
              .append(String.format(Locale.US, "%.1f", a.getDurationSeconds() / 60.0)).append(',')
              .append(a.getTotalScore()).append(',')
              .append(a.getMaxPossibleScore()).append(',')
              .append(a.getScoreOn10()).append(',')
              .append(a.getCheatWarningCount()).append(',')
              .append(csv(a.getReasonLabel())).append(',')
              .append(a.getStatus()).append(',')
              .append(csv(a.getIpAddress())).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("ket-qua-de-" + id + ".csv", StandardCharsets.UTF_8).build().toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String csv(String s) {
        if (s == null) return "";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
