package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "video_interactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VideoInteraction {

    public enum QuestionType {
        MULTIPLE_CHOICE, TRUE_FALSE, SHORT_ANSWER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id", nullable = false)
    private CourseLesson lesson;

    @Column(name = "timestamp_seconds", nullable = false)
    private int timestampSeconds;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", length = 30)
    @Builder.Default
    private QuestionType questionType = QuestionType.MULTIPLE_CHOICE;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(name = "options_text", columnDefinition = "TEXT")
    private String optionsText; // Phân cách bằng dấu |

    @Column(name = "correct_answer", nullable = false, length = 500)
    private String correctAnswer;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "is_required", nullable = false)
    @Builder.Default
    private boolean required = true;

    public QuestionType getEffectiveQuestionType() {
        return questionType != null ? questionType : QuestionType.MULTIPLE_CHOICE;
    }

    public String getTypeLabel() {
        return switch (getEffectiveQuestionType()) {
            case TRUE_FALSE -> "Đúng / Sai";
            case SHORT_ANSWER -> "Trả lời ngắn";
            default -> "Trắc nghiệm";
        };
    }

    public String getFormattedTimestamp() {
        int s = Math.max(0, timestampSeconds);
        int h = s / 3600;
        int m = (s % 3600) / 60;
        int r = s % 60;
        if (h > 0) return String.format("%d:%02d:%02d", h, m, r);
        return String.format("%02d:%02d", m, r);
    }

    public String[] getOptionsArray() {
        if (getEffectiveQuestionType() == QuestionType.TRUE_FALSE) {
            return new String[]{"Đúng", "Sai"};
        }
        if (optionsText == null || optionsText.isBlank()) return new String[0];
        return optionsText.split("\\|");
    }

    public boolean checkAnswer(String selected) {
        if (selected == null || correctAnswer == null) return false;
        return correctAnswer.trim().equalsIgnoreCase(selected.trim());
    }
}
