package com.doan.service;

import com.doan.entity.Exam;
import com.doan.entity.Question;
import com.doan.entity.QuestionOption;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ phân tích đề trắc nghiệm dán nhanh từ văn bản / Word (tương tự examImportUtils.ts).
 * Hỗ trợ:
 *   Câu 1: Nội dung câu hỏi?
 *   A. Phương án 1
 *   *B. Phương án đúng (có dấu * phía trước)
 *   C. Phương án 3
 *   D. Phương án 4
 *   (Hoặc dòng: "Đáp án: B" / "Giải thích: ...")
 */
@Service
public class ExamTextImportService {

    private static final Pattern QUESTION_START = Pattern.compile(
            "^(?:Câu(?:\\s+số)?|Question|Bài)\\s*(\\d+)\\s*[.:：)/\\-]\\s*(.+)$|^(\\d+)\\s*[.:)/]\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern OPTION_LINE = Pattern.compile(
            "^(\\*?)\\s*([A-F])\\s*[.:：)/]\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern ANSWER_KEY_LINE = Pattern.compile(
            "^(?:Đáp\\s*án(?:\\s*đúng)?(?:\\s*là)?|Answer)\\s*[:：]?\\s*([A-F](?:\\s*[,;&]\\s*[A-F])*)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    /** Tiêu đề bảng đáp án cuối đề, ví dụ "BẢNG ĐÁP ÁN" hoặc "ĐÁP ÁN". */
    private static final Pattern ANSWER_TABLE_HEADER = Pattern.compile(
            "^(?:Bảng\\s*)?Đáp\\s*án\\s*[:：]?\\s*$|^Answer\\s*key\\s*[:：]?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    /** Một ô trong bảng đáp án: "1A", "1.A", "1-B", "12: C". */
    private static final Pattern ANSWER_TABLE_ITEM = Pattern.compile(
            "(\\d+)\\s*[.\\-:)]?\\s*([A-F])(?![\\p{L}])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern EXPLANATION_LINE = Pattern.compile(
            "^(?:Giải\\s*thích|Lời\\s*giải|HD|Hướng\\s*dẫn)\\s*[:：]\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    public List<Question> parseQuestions(String rawText, Exam exam, double scorePerQuestion) {
        if (rawText == null || rawText.isBlank()) return List.of();

        String normalized = rawText
                .replace("\uFEFF", "")
                .replace("\u00A0", " ")
                .replace("＊", "*")
                .replace("\r\n", "\n")
                .replace("\r", "\n");

        // Tách trường hợp nhiều đáp án A. B. C. D. nằm chung 1 dòng
        normalized = normalized.replaceAll("\\s+(\\*?[A-D]\\s*[.:)/]\\s+)", "\n$1");

        String[] lines = normalized.split("\n");
        List<Question> result = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();   // số thứ tự "Câu N" của từng câu đã nhận diện

        // Nếu văn bản có đánh số "Câu N", bỏ qua phần tiêu đề / hướng dẫn trước câu đầu tiên
        boolean hasNumbered = false;
        for (String l : lines) {
            if (QUESTION_START.matcher(l.trim()).matches()) { hasNumbered = true; break; }
        }
        boolean beforeFirst = hasNumbered;
        Question current = null;
        Integer currentNumber = null;
        boolean inAnswerTable = false;
        java.util.Map<Integer, Integer> answerTable = new java.util.LinkedHashMap<>();

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (ANSWER_TABLE_HEADER.matcher(line).matches()) {
                inAnswerTable = true;
                continue;
            }
            if (inAnswerTable) {
                Matcher item = ANSWER_TABLE_ITEM.matcher(line);
                while (item.find()) {
                    answerTable.put(Integer.parseInt(item.group(1)),
                            Character.toUpperCase(item.group(2).charAt(0)) - 'A');
                }
                continue;
            }

            Matcher ansMatcher = ANSWER_KEY_LINE.matcher(line);
            if (ansMatcher.find() && current != null && !current.getOptions().isEmpty()) {
                java.util.Set<Integer> idxs = new java.util.HashSet<>();
                for (char c : ansMatcher.group(1).toUpperCase().toCharArray()) {
                    if (c >= 'A' && c <= 'F') idxs.add(c - 'A');
                }
                for (int i = 0; i < current.getOptions().size(); i++) {
                    current.getOptions().get(i).setCorrect(idxs.contains(i));
                }
                continue;
            }

            Matcher expMatcher = EXPLANATION_LINE.matcher(line);
            if (expMatcher.find() && current != null) {
                current.setExplanation(expMatcher.group(1).trim());
                continue;
            }

            Matcher optMatcher = OPTION_LINE.matcher(line);
            if (optMatcher.matches() && current != null) {
                boolean starred = "*".equals(optMatcher.group(1));
                String optContent = optMatcher.group(3).trim();
                current.getOptions().add(QuestionOption.builder()
                        .question(current)
                        .content(optContent)
                        .correct(starred)
                        .build());
                continue;
            }

            Matcher qMatcher = QUESTION_START.matcher(line);
            if (beforeFirst && !qMatcher.matches()) continue;
            beforeFirst = false;
            if (qMatcher.matches()) {
                if (finalizeQuestion(current, result)) numbers.add(currentNumber);
                String qContent = qMatcher.group(2) != null ? qMatcher.group(2) : qMatcher.group(4);
                String qNo = qMatcher.group(1) != null ? qMatcher.group(1) : qMatcher.group(3);
                currentNumber = Integer.parseInt(qNo);
                current = Question.builder()
                        .exam(exam)
                        .content(qContent.trim())
                        .score(scorePerQuestion)
                        .questionType(Question.QuestionType.SINGLE_CHOICE)
                        .options(new ArrayList<>())
                        .build();
            } else if (current == null) {
                currentNumber = null;
                current = Question.builder()
                        .exam(exam)
                        .content(line)
                        .score(scorePerQuestion)
                        .questionType(Question.QuestionType.SINGLE_CHOICE)
                        .options(new ArrayList<>())
                        .build();
            } else if (current.getOptions().isEmpty()) {
                current.setContent(current.getContent() + "\n" + line);
            }
        }

        if (finalizeQuestion(current, result)) numbers.add(currentNumber);

        // Áp dụng bảng đáp án cuối đề (nếu có) theo số thứ tự câu
        for (java.util.Map.Entry<Integer, Integer> e : answerTable.entrySet()) {
            int qIndex = numbers.indexOf(e.getKey());
            if (qIndex < 0) qIndex = e.getKey() - 1;   // đề không đánh số: dùng thứ tự
            if (qIndex < 0 || qIndex >= result.size()) continue;
            Question q = result.get(qIndex);
            if (e.getValue() >= q.getOptions().size()) continue;
            for (int i = 0; i < q.getOptions().size(); i++) {
                q.getOptions().get(i).setCorrect(i == e.getValue());
            }
            q.setQuestionType(Question.QuestionType.SINGLE_CHOICE);
        }
        return result;
    }

    private boolean finalizeQuestion(Question q, List<Question> out) {
        if (q == null || q.getContent() == null || q.getContent().isBlank()) return false;
        if (!q.getOptions().isEmpty()) {
            long correctCount = q.getOptions().stream().filter(QuestionOption::isCorrect).count();
            // Không tự đoán đáp án: câu chưa đánh dấu sẽ được cảnh báo để giáo viên chọn lại
            if (correctCount > 1) {
                q.setQuestionType(Question.QuestionType.MULTI_CHOICE);
            }
        } else {
            q.setQuestionType(Question.QuestionType.TEXT);
        }
        out.add(q);
        return true;
    }
}
