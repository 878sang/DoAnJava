package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.GeminiAiService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ApiController {

    private final UserRepository userRepo;
    private final AppNotificationRepository notificationRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final LessonProgressRepository lessonProgressRepo;
    private final VideoInteractionRepository interactionRepo;
    private final VideoInteractionResponseRepository interactionResponseRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final GeminiAiService geminiAiService;

    @SuppressWarnings("unchecked")
    @PostMapping("/ai/chat")
    public ResponseEntity<?> aiChat(@RequestBody Map<String, Object> body, HttpSession session) {
        User user = getSessionUser(session);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        String message = body.get("message") != null ? body.get("message").toString().trim() : "";
        Long lessonId = parseLong(body.get("lessonId"));
        Long documentId = parseLong(body.get("documentId"));
        String documentTitle = body.get("documentTitle") != null ? body.get("documentTitle").toString().trim() : null;
        Integer videoTimestamp = parseInt(body.get("videoTimestamp"));
        String frameBase64 = body.get("frameBase64") != null ? body.get("frameBase64").toString().trim() : null;
        if (frameBase64 != null && frameBase64.length() > 2_000_000) {
            frameBase64 = null; // giới hạn kích thước ảnh chụp màn hình video (~1.5MB)
        }
        java.util.List<Map<String, String>> history = body.get("history") instanceof java.util.List<?> list
                ? (java.util.List<Map<String, String>>) list
                : null;
        if (message.isBlank() || message.length() > 4000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Câu hỏi phải có từ 1 đến 4000 ký tự."));
        }

        CourseLesson lesson = lessonId == null ? null : lessonRepo.findById(lessonId).orElse(null);
        if (lessonId != null && lesson == null) return ResponseEntity.notFound().build();
        if (lesson != null && !canAccessCourse(user, lesson.getCourse())) return forbidden();

        String reply = geminiAiService.ask(message, lessonId, documentId, documentTitle, history, videoTimestamp, frameBase64, user);
        return ResponseEntity.ok(Map.of("success", true, "response", reply));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<?> markNotificationsRead(HttpSession session) {
        User user = getSessionUser(session);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        var list = notificationRepo.findByUserOrderByCreatedAtDesc(user);
        list.forEach(n -> n.setRead(true));
        notificationRepo.saveAll(list);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/student/lessons/{lessonId}/complete")
    public ResponseEntity<?> toggleLessonComplete(@PathVariable Long lessonId, HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();
        if (!canAccessCourse(student, lesson.getCourse())) return forbidden();

        // Bài học có video bắt buộc xem xong mới hoàn thành, không cho bấm thủ công
        if (lesson.getVideoType() != CourseLesson.VideoType.NONE) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Bài học có video cần xem xong để hệ thống tự động ghi nhận hoàn thành."
            ));
        }

        LessonProgress progress = lessonProgressRepo.findByStudentAndLesson(student, lesson)
                .orElseGet(() -> LessonProgress.builder().student(student).course(lesson.getCourse()).lesson(lesson).build());
        boolean nextState = !progress.isCompleted();
        progress.setCompleted(nextState);
        progress.setCompletedAt(nextState ? LocalDateTime.now() : null);
        lessonProgressRepo.save(progress);
        return ResponseEntity.ok(Map.of("completed", nextState));
    }

    @PostMapping("/student/lessons/{lessonId}/video-position")
    public ResponseEntity<?> updateVideoPosition(@PathVariable Long lessonId,
                                                 @RequestBody Map<String, Object> body,
                                                 HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();
        if (!canAccessCourse(student, lesson.getCourse())) return forbidden();

        Integer requested = parseInt(body.get("position"));
        Integer clientDuration = parseInt(body.get("duration"));
        boolean ended = Boolean.TRUE.equals(body.get("ended"));

        int effectiveDuration = (clientDuration != null && clientDuration > 0)
                ? clientDuration
                : Math.max(lesson.getDurationSeconds(), 0);
        int maxAllowed = effectiveDuration > 0 ? effectiveDuration + 15 : Integer.MAX_VALUE;

        if (requested == null || requested < 0 || requested > maxAllowed) {
            return ResponseEntity.badRequest().body(Map.of("error", "Vị trí video không hợp lệ."));
        }

        LessonProgress progress = lessonProgressRepo.findByStudentAndLesson(student, lesson)
                .orElseGet(() -> LessonProgress.builder().student(student).course(lesson.getCourse()).lesson(lesson).build());
        int previous = progress.getLastPositionSeconds();
        // Đã hoàn thành bài học -> cho phép tua tự do. Chưa hoàn thành -> chặn tua vượt tiến độ đã xem.
        if (!progress.isCompleted() && lesson.isPreventSkip() && requested > previous + 20) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Không thể tua vượt quá tiến độ đã xem.", "position", previous));
        }

        int newPos = Math.max(previous, requested);
        progress.setLastPositionSeconds(newPos);

        // Kiểm tra xem học sinh đã hoàn thành tất cả câu hỏi tương tác của bài chưa
        var allInteractions = interactionRepo.findByLessonOrderByTimestampSecondsAsc(lesson);
        var userResponses = interactionResponseRepo.findByStudentAndInteractionLesson(student, lesson);
        int totalInteractions = allInteractions.size();
        int answeredInteractions = userResponses.size();
        int pendingInteractions = Math.max(0, totalInteractions - answeredInteractions);

        boolean justCompleted = false;
        int percent = effectiveDuration > 0 ? Math.min(100, (int) Math.round((newPos * 100.0) / effectiveDuration)) : (ended ? 100 : 0);
        boolean watchedEnough = ended || (effectiveDuration > 0 && percent >= 95);

        if (!progress.isCompleted() && watchedEnough && pendingInteractions == 0) {
            progress.setCompleted(true);
            progress.setCompletedAt(LocalDateTime.now());
            percent = 100;
            justCompleted = true;
        } else if (progress.isCompleted()) {
            percent = 100;
        } else if (watchedEnough && pendingInteractions > 0) {
            // Đã xem gần hết video nhưng chưa hoàn thành câu hỏi tương tác -> chưa chốt 100%
            percent = Math.min(percent, 99);
        }

        lessonProgressRepo.save(progress);

        int totalLessons = lessonRepo.findByCourseOrderByPositionAsc(lesson.getCourse()).size();
        long completedCount = lessonProgressRepo.countByStudentAndCourseAndCompletedTrue(student, lesson.getCourse());
        int courseProgressPercent = calculateCourseAverageProgress(student, lesson.getCourse());

        return ResponseEntity.ok(Map.of(
                "position", progress.getLastPositionSeconds(),
                "completed", progress.isCompleted(),
                "justCompleted", justCompleted,
                "percent", percent,
                "pendingInteractions", pendingInteractions,
                "courseProgressPercent", courseProgressPercent,
                "completedCount", completedCount,
                "totalLessons", totalLessons
        ));
    }

    @PostMapping("/student/interactions/{interactionId}/answer")
    public ResponseEntity<?> answerVideoInteraction(@PathVariable Long interactionId,
                                                    @RequestBody Map<String, String> body,
                                                    HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        VideoInteraction interaction = interactionRepo.findById(interactionId).orElse(null);
        if (interaction == null) return ResponseEntity.notFound().build();
        if (!canAccessCourse(student, interaction.getLesson().getCourse())) return forbidden();

        String selected = body.getOrDefault("answer", "").trim();
        if (selected.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "Chưa chọn đáp án."));

        // Học sinh không được sửa đáp án sau khi đã trả lời (giống CNPM_QLhoclieu)
        var existingOpt = interactionResponseRepo.findByInteractionAndStudent(interaction, student);
        boolean alreadyAnswered = existingOpt.isPresent();
        VideoInteractionResponse resp;
        if (alreadyAnswered) {
            resp = existingOpt.get();
        } else {
            boolean isCorrect = interaction.checkAnswer(selected);
            resp = interactionResponseRepo.save(VideoInteractionResponse.builder()
                    .interaction(interaction)
                    .student(student)
                    .selectedAnswer(selected)
                    .correct(isCorrect)
                    .build());
        }

        var allInteractions = interactionRepo.findByLessonOrderByTimestampSecondsAsc(interaction.getLesson());
        var userResponses = interactionResponseRepo.findByStudentAndInteractionLesson(student, interaction.getLesson());
        int total = allInteractions.size();
        int answered = userResponses.size();
        int pendingInteractions = Math.max(0, total - answered);
        long correctCount = userResponses.stream().filter(VideoInteractionResponse::isCorrect).count();
        double score10 = total > 0 ? Math.round((correctCount * 100.0) / total) / 10.0 : 0.0;

        // Đồng bộ tiến độ học tập: nếu đã trả lời hết câu tương tác và đã xem >= 95% video thì tự động hoàn thành bài học
        CourseLesson lesson = interaction.getLesson();
        LessonProgress progress = lessonProgressRepo.findByStudentAndLesson(student, lesson).orElse(null);
        boolean lessonCompleted = progress != null && progress.isCompleted();
        boolean justCompleted = false;
        if (!lessonCompleted && pendingInteractions == 0 && progress != null && lesson.getDurationSeconds() > 0) {
            int watchPct = (int) Math.round((progress.getLastPositionSeconds() * 100.0) / lesson.getDurationSeconds());
            if (watchPct >= 95) {
                progress.setCompleted(true);
                progress.setCompletedAt(LocalDateTime.now());
                lessonProgressRepo.save(progress);
                lessonCompleted = true;
                justCompleted = true;
            }
        }

        int totalLessons = lessonRepo.findByCourseOrderByPositionAsc(lesson.getCourse()).size();
        long completedCount = lessonProgressRepo.countByStudentAndCourseAndCompletedTrue(student, lesson.getCourse());
        int courseProgressPercent = calculateCourseAverageProgress(student, lesson.getCourse());

        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("alreadyAnswered", alreadyAnswered);
        result.put("correct", resp.isCorrect());
        result.put("selectedAnswer", resp.getSelectedAnswer());
        result.put("correctAnswer", interaction.getCorrectAnswer());
        result.put("explanation", interaction.getExplanation() != null ? interaction.getExplanation() : "");
        result.put("lessonCompleted", lessonCompleted);
        result.put("justCompleted", justCompleted);
        result.put("courseProgressPercent", courseProgressPercent);
        result.put("completedCount", completedCount);
        result.put("totalLessons", totalLessons);
        result.put("stats", Map.of(
                "total", total,
                "answered", answered,
                "pending", pendingInteractions,
                "correct", correctCount,
                "score10", score10
        ));
        return ResponseEntity.ok(result);
    }

    @PostMapping("/student/lessons/{lessonId}/discussions")
    public ResponseEntity<?> postDiscussion(@PathVariable Long lessonId,
                                            @RequestBody Map<String, Object> body,
                                            HttpSession session) {
        User user = getSessionUser(session);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();
        if (!canAccessCourse(user, lesson.getCourse())) return forbidden();

        String content = body.get("content") != null ? body.get("content").toString().trim() : "";
        if (content.isEmpty() || content.length() > 4000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Nội dung phải có từ 1 đến 4000 ký tự."));
        }
        Long parentId = parseLong(body.get("parentId"));
        LessonDiscussion parent = parentId == null ? null : discussionRepo.findById(parentId).orElse(null);
        if (parentId != null && (parent == null || !parent.getLesson().getId().equals(lessonId))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Thảo luận cha không hợp lệ."));
        }
        Integer videoTs = parseInt(body.get("videoTimestampSeconds"));
        if (videoTs != null && (videoTs < 0 || videoTs > lesson.getDurationSeconds())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Mốc thời gian video không hợp lệ."));
        }

        LessonDiscussion saved = discussionRepo.save(LessonDiscussion.builder()
                .course(lesson.getCourse()).lesson(lesson).user(user).parent(parent)
                .videoTimestampSeconds(videoTs).content(content).build());
        return ResponseEntity.ok(Map.of("id", saved.getId(), "author", user.getFullName(),
                "role", user.getRole().name(), "content", saved.getContent()));
    }

    @PostMapping("/student/attempts/{attemptId}/cheat-warning")
    public ResponseEntity<?> recordCheatWarning(@PathVariable Long attemptId, HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElse(null);
        if (attempt == null) return ResponseEntity.notFound().build();
        if (!attempt.getStudent().getId().equals(student.getId())) return forbidden();
        attempt.setCheatWarningCount(attempt.getCheatWarningCount() + 1);
        attemptRepo.save(attempt);
        return ResponseEntity.ok(Map.of("warnings", attempt.getCheatWarningCount()));
    }

    private int calculateCourseAverageProgress(User student, Course course) {
        var lessons = lessonRepo.findByCourseOrderByPositionAsc(course);
        if (lessons.isEmpty()) return 0;
        var progresses = lessonProgressRepo.findByStudentAndCourse(student, course);
        int sumPct = 0;
        for (CourseLesson ls : lessons) {
            LessonProgress p = progresses.stream()
                    .filter(pr -> pr.getLesson().getId().equals(ls.getId()))
                    .findFirst().orElse(null);
            if (p == null) continue;
            if (p.isCompleted()) {
                sumPct += 100;
            } else if (ls.getDurationSeconds() > 0) {
                sumPct += Math.min(99, (int) Math.round((p.getLastPositionSeconds() * 100.0) / ls.getDurationSeconds()));
            }
        }
        return (int) Math.round(sumPct * 1.0 / lessons.size());
    }

    private boolean canAccessCourse(User user, Course course) {
        if (user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.TEACHER) return true;
        if (course.getSchoolClass() != null) {
            boolean inClass = course.getSchoolClass().getStudents().stream()
                    .anyMatch(s -> s.getId().equals(user.getId()));
            if (!inClass) return false;
        } else if (!course.isPublic()) {
            return false;
        }
        return enrollmentRepo.existsByCourseAndStudent(course, user);
    }

    private ResponseEntity<Map<String, String>> forbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Bạn không có quyền truy cập nội dung này."));
    }

    private Long parseLong(Object obj) {
        if (obj == null || obj.toString().isBlank()) return null;
        try { return Long.parseLong(obj.toString()); } catch (NumberFormatException e) { return null; }
    }

    private Integer parseInt(Object obj) {
        if (obj == null || obj.toString().isBlank()) return null;
        try { return Integer.parseInt(obj.toString()); } catch (NumberFormatException e) { return null; }
    }

    private User getSessionUser(HttpSession session) {
        Object id = session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        if (id instanceof Long userId) return userRepo.findById(userId).orElse(null);
        return null;
    }
}
