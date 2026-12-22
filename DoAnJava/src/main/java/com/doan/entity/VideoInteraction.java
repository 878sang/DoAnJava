package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "video_interactions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class VideoInteraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id", nullable = false)
    private CourseLesson lesson;

    @Column(name = "timestamp_seconds", nullable = false)
    private int timestampSeconds;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String question;

    @Column(name = "options_text", columnDefinition = "TEXT")
    private String optionsText; // Phân cách bằng dấu |

    @Column(name = "correct_answer", nullable = false, length = 500)
    private String correctAnswer;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    public String[] getOptionsArray() {
        if (optionsText == null || optionsText.isBlank()) return new String[0];
        return optionsText.split("\\|");
    }
}
