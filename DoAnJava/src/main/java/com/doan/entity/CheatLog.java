package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/** Nhật ký từng hành vi nghi vấn gian lận trong một lượt làm bài. */
@Entity
@Table(name = "cheat_logs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CheatLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attempt_id", nullable = false)
    private ExamAttempt attempt;

    /** TAB_HIDDEN, WINDOW_BLUR, EXIT_FULLSCREEN, COPY, PASTE, RIGHT_CLICK, DEVTOOLS, PRINT_SCREEN, MULTI_TAB ... */
    @Column(name = "event_type", length = 40, nullable = false)
    private String eventType;

    @Column(length = 500)
    private String detail;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public String getLabel() {
        return switch (eventType) {
            case "TAB_HIDDEN" -> "Chuyển tab / thu nhỏ cửa sổ";
            case "WINDOW_BLUR" -> "Rời khỏi cửa sổ bài thi";
            case "EXIT_FULLSCREEN" -> "Thoát chế độ toàn màn hình";
            case "COPY" -> "Sao chép nội dung";
            case "PASTE" -> "Dán nội dung";
            case "RIGHT_CLICK" -> "Nhấn chuột phải";
            case "DEVTOOLS" -> "Mở công cụ nhà phát triển";
            case "PRINT_SCREEN" -> "Chụp màn hình / in trang";
            case "MULTI_TAB" -> "Mở bài thi ở tab/thiết bị khác";
            default -> eventType;
        };
    }
}
