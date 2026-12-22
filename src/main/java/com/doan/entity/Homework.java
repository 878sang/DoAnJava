package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "homeworks")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Homework {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id")
    private SchoolClass schoolClass;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "chapter_id")
    private CourseChapter chapter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    private CourseLesson lesson;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "submission_mode", nullable = false, length = 20)
    @Builder.Default
    private String submissionMode = "file"; // file, answers

    @Column(name = "question_count")
    private Integer questionCount;

    @Column(name = "answer_key", columnDefinition = "TEXT")
    private String answerKey; // VD: "A,B,C,D,A"

    @Column(name = "show_answer_to_students", nullable = false)
    @Builder.Default
    private boolean showAnswerToStudents = true;

    private LocalDateTime deadline;

    @Column(name = "attachment_url", columnDefinition = "TEXT")
    private String attachmentUrl;

    @OneToMany(mappedBy = "homework", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("submitTime DESC")
    @Builder.Default
    private List<HomeworkSubmission> submissions = new ArrayList<>();

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public boolean isOverdue() {
        return deadline != null && LocalDateTime.now().isAfter(deadline);
    }

    public String[] getAnswerKeyArray() {
        if (answerKey == null || answerKey.isBlank()) return new String[0];
        return answerKey.split(",");
    }
}
