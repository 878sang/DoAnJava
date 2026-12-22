package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "homework_submissions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class HomeworkSubmission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "homework_id", nullable = false)
    private Homework homework;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Column(columnDefinition = "TEXT")
    private String answers; // VD: "A,B,D,D,A" cho bài tập trắc nghiệm phiếu trả lời

    @Column(name = "file_url", columnDefinition = "TEXT")
    private String fileUrl;

    private Double score;

    @Column(name = "teacher_feedback", columnDefinition = "TEXT")
    private String teacherFeedback;

    @Column(name = "submit_time")
    private LocalDateTime submitTime;

    @PrePersist
    protected void onCreate() {
        if (submitTime == null) submitTime = LocalDateTime.now();
    }

    public boolean isLate() {
        return submitTime != null
                && homework != null
                && homework.getDeadline() != null
                && submitTime.isAfter(homework.getDeadline());
    }
}
