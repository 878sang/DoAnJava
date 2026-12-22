package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "exam_attempts")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ExamAttempt {

    public enum Status {
        DOING, SUBMITTED, GRADED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exam_id", nullable = false)
    private Exam exam;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "submit_time")
    private LocalDateTime submitTime;

    @Column(name = "total_score", nullable = false)
    @Builder.Default
    private double totalScore = 0.0;

    @Column(name = "max_possible_score", nullable = false)
    @Builder.Default
    private double maxPossibleScore = 10.0;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    @Builder.Default
    private Status status = Status.DOING;

    @Column(name = "cheat_warning_count", nullable = false)
    @Builder.Default
    private int cheatWarningCount = 0;

    /** Hạn nộp bài tính phía máy chủ (giờ bắt đầu + thời lượng, không vượt quá giờ đóng đề). */
    @Column(name = "deadline")
    private LocalDateTime deadline;

    /** Thứ tự câu hỏi đã tráo, lưu dạng "12,5,9" để tải lại trang không bị đổi đề. */
    @Column(name = "question_order", columnDefinition = "TEXT")
    private String questionOrder;

    /** Thứ tự đáp án đã tráo, dạng "12:40,41,39;5:20,22,21". */
    @Column(name = "option_order", columnDefinition = "TEXT")
    private String optionOrder;

    /** Bài làm tự lưu (chuỗi form-urlencoded) để khôi phục khi mất mạng / hết giờ. */
    @Column(name = "draft_answers", columnDefinition = "TEXT")
    private String draftAnswers;

    @Column(name = "last_saved_at")
    private LocalDateTime lastSavedAt;

    /** Mã phiên làm bài: chỉ tab/thiết bị mở gần nhất được phép lưu và nộp. */
    @Column(name = "session_token", length = 64)
    private String sessionToken;

    /** NORMAL, TIMEOUT, CHEAT, PRACTICE */
    @Column(name = "submit_reason", length = 20)
    private String submitReason;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(name = "is_practice")
    private Boolean practice;

    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    @Builder.Default
    private List<CheatLog> cheatLogs = new ArrayList<>();

    @OneToMany(mappedBy = "attempt", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<AttemptAnswer> answers = new ArrayList<>();

    public boolean isPracticeAttempt() {
        return Boolean.TRUE.equals(practice);
    }

    public double getScoreOn10() {
        return maxPossibleScore > 0 ? Math.round(totalScore * 100.0 / maxPossibleScore) / 10.0 : 0.0;
    }

    public String getReasonLabel() {
        if (isPracticeAttempt()) return "Ôn luyện";
        if (submitReason == null) return status == Status.DOING ? "Đang làm" : "Tự nộp";
        return switch (submitReason) {
            case "TIMEOUT" -> "Hết giờ – tự thu";
            case "CHEAT" -> "Vi phạm – tự thu";
            case "TEACHER" -> "Giáo viên thu bài";
            default -> "Tự nộp";
        };
    }

    public long getDurationSeconds() {
        if (startTime == null || submitTime == null) return 0;
        return java.time.Duration.between(startTime, submitTime).getSeconds();
    }

    @PrePersist
    protected void onCreate() {
        if (startTime == null) startTime = LocalDateTime.now();
    }
}
