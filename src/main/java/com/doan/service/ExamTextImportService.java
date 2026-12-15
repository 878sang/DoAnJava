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
            "^(?:Câu(?:\\s+số)?|Question|Bài)\\s*\\d+\\s*[.:：)/\\-]\\s*(.+)$|^\\d+\\s*[.:)/]\\s+(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern OPTION_LINE = Pattern.compile(
            "^(\\*?)\\s*([A-F])\\s*[.:：)/]\\s*(.+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern ANSWER_KEY_LINE = Pattern.compile(
            "^(?:Đáp\\s*án(?:\\s*đúng)?(?:\\s*là)?|Answer)\\s*[:：]?\\s*([A-F])\\b",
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
        Question current = null;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            Matcher ansMatcher = ANSWER_KEY_LINE.matcher(line);
            if (ansMatcher.find() && current != null && !current.getOptions().isEmpty()) {
                int idx = Character.toUpperCase(ansMatcher.group(1).charAt(0)) - 'A';
                for (int i = 0; i < current.getOptions().size(); i++) {
                    current.getOptions().get(i).setCorrect(i == idx);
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
            if (qMatcher.matches()) {
                finalizeQuestion(current, result);
                String qContent = qMatcher.group(1) != null ? qMatcher.group(1) : qMatcher.group(2);
                current = Question.builder()
                        .exam(exam)
                        .content(qContent.trim())
                        .score(scorePerQuestion)
                        .questionType(Question.QuestionType.SINGLE_CHOICE)
                        .options(new ArrayList<>())
                        .build();
            } else if (current == null) {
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

        finalizeQuestion(current, result);
        return result;
    }

    private void finalizeQuestion(Question q, List<Question> out) {
        if (q == null || q.getContent() == null || q.getContent().isBlank()) return;
        if (!q.getOptions().isEmpty()) {
            long correctCount = q.getOptions().stream().filter(QuestionOption::isCorrect).count();
            if (correctCount == 0) {
                q.getOptions().get(0).setCorrect(true);
            } else if (correctCount > 1) {
                q.setQuestionType(Question.QuestionType.MULTI_CHOICE);
            }
        } else {
            q.setQuestionType(Question.QuestionType.TEXT);
        }
        out.add(q);
    }
}
