package com.doan.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "course_lessons")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CourseLesson {

    public enum VideoType {
        NONE, UPLOAD, YOUTUBE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id", nullable = false)
    private Course course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "chapter_id", nullable = false)
    private CourseChapter chapter;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "video_type", length = 20)
    @Builder.Default
    private VideoType videoType = VideoType.NONE;

    @Column(name = "video_url", columnDefinition = "TEXT")
    private String videoUrl;

    @Column(name = "duration_seconds", nullable = false)
    @Builder.Default
    private int durationSeconds = 0;

    @Column(name = "prevent_skip", nullable = false)
    @Builder.Default
    private boolean preventSkip = true;

    @Column(nullable = false)
    @Builder.Default
    private int position = 0;

    public String getFormattedDuration() {
        if (durationSeconds <= 0) return "—";
        int h = durationSeconds / 3600;
        int m = (durationSeconds % 3600) / 60;
        int s = durationSeconds % 60;
        if (h > 0) {
            return String.format("%d:%02d:%02d", h, m, s);
        }
        return String.format("%02d:%02d", m, s);
    }

    public String getYoutubeEmbedUrl() {
        if (videoUrl == null || videoUrl.isBlank()) return "";
        String id = videoUrl.trim();
        if (id.contains("v=")) {
            id = id.substring(id.indexOf("v=") + 2);
            int amp = id.indexOf('&');
            if (amp > 0) id = id.substring(0, amp);
        } else if (id.contains("youtu.be/")) {
            id = id.substring(id.indexOf("youtu.be/") + 9);
            int q = id.indexOf('?');
            if (q > 0) id = id.substring(0, q);
        } else if (id.contains("/embed/")) {
            return videoUrl;
        }
        return "https://www.youtube.com/embed/" + id + "?rel=0";
    }
}
