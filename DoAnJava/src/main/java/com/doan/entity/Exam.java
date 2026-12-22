package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "exams")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Exam {

    public enum ExamType {
        EXAM, PRACTICE
    }

    public enum Status {
        DRAFT, PUBLISHED, CLOSED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "teacher_id", nullable = false)
    private User teacher;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "folder_id")
    private Folder folder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "class_id")
    private SchoolClass schoolClass;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lesson_id")
    private CourseLesson lesson;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    @Builder.Default
    private ExamType type = ExamType.EXAM;

    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private int maxAttempts = 1;

    @Column(nullable = false)
    @Builder.Default
    private int duration = 45;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    @Builder.Default
    private Status status = Status.PUBLISHED;

    @Column(name = "is_strict", nullable = false)
    @Builder.Default
    private boolean strict = false;

    @Column(name = "show_results", nullable = false)
    @Builder.Default
    private boolean showResults = true;

    @Column(name = "shuffle_questions", nullable = false)
    @Builder.Default
    private boolean shuffleQuestions = false;

    @Column(name = "shuffle_answers", nullable = false)
    @Builder.Default
    private boolean shuffleAnswers = false;

    // ===== Lịch thi & mã vào thi =====
    @Column(name = "start_at")
    private LocalDateTime startAt;

    @Column(name = "end_at")
    private LocalDateTime endAt;

    @Column(name = "access_code", length = 50)
    private String accessCode;

    // ===== Chống gian lận =====
    /** Số lần vi phạm tối đa trước khi hệ thống tự thu bài (0 hoặc null = không tự thu). */
    @Column(name = "max_cheat_warnings")
    private Integer maxCheatWarnings;

    /** Bắt buộc làm bài ở chế độ toàn màn hình. */
    @Column(name = "require_fullscreen")
    private Boolean requireFullscreen;

    @OneToMany(mappedBy = "exam", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    @Builder.Default
    private List<Question> questions = new ArrayList<>();

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public int getCheatLimit() {
        return maxCheatWarnings == null ? 0 : Math.max(0, maxCheatWarnings);
    }

    public boolean isFullscreenRequired() {
        return Boolean.TRUE.equals(requireFullscreen);
    }

    public boolean hasAccessCode() {
        return accessCode != null && !accessCode.isBlank();
    }

    public boolean isPractice() {
        return type == ExamType.PRACTICE;
    }

    /** Đề đang trong khung giờ cho phép làm bài. */
    public boolean isOpenAt(LocalDateTime now) {
        if (startAt != null && now.isBefore(startAt)) return false;
        if (endAt != null && now.isAfter(endAt)) return false;
        return true;
    }

    public boolean isNotStartedAt(LocalDateTime now) {
        return startAt != null && now.isBefore(startAt);
    }

    public boolean isEndedAt(LocalDateTime now) {
        return endAt != null && now.isAfter(endAt);
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }
}
