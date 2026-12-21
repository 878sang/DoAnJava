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
    private final LessonDiscussionRepository discussionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final GeminiAiService geminiAiService;

    @PostMapping("/ai/chat")
    public ResponseEntity<?> aiChat(@RequestBody Map<String, Object> body, HttpSession session) {
        User user = getSessionUser(session);
        if (user == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        String message = body.get("message") != null ? body.get("message").toString().trim() : "";
        Long lessonId = parseLong(body.get("lessonId"));
        Long documentId = parseLong(body.get("documentId"));
        if (message.isBlank() || message.length() > 4000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Câu hỏi phải có từ 1 đến 4000 ký tự."));
        }

        CourseLesson lesson = lessonId == null ? null : lessonRepo.findById(lessonId).orElse(null);
        if (lessonId != null && lesson == null) return ResponseEntity.notFound().build();
        if (lesson != null && !canAccessCourse(user, lesson.getCourse())) return forbidden();

        String reply = geminiAiService.ask(message, lessonId, documentId, user);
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
        if (requested == null || requested < 0 || requested > lesson.getDurationSeconds()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Vị trí video không hợp lệ."));
        }

        LessonProgress progress = lessonProgressRepo.findByStudentAndLesson(student, lesson)
                .orElseGet(() -> LessonProgress.builder().student(student).course(lesson.getCourse()).lesson(lesson).build());
        int previous = progress.getLastPositionSeconds();
        // Chỉ cho phép tiến thêm một khoảng nhỏ mỗi lần cập nhật; người học vẫn có thể tua lùi.
        if (lesson.isPreventSkip() && requested > previous + 20) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Không thể tua vượt quá tiến độ đã xem.", "position", previous));
        }
        progress.setLastPositionSeconds(Math.max(previous, requested));
        lessonProgressRepo.save(progress);
        return ResponseEntity.ok(Map.of("position", progress.getLastPositionSeconds()));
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
        boolean isCorrect = interaction.getCorrectAnswer().equalsIgnoreCase(selected);
        return ResponseEntity.ok(Map.of(
                "correct", isCorrect,
                "correctAnswer", interaction.getCorrectAnswer(),
                "explanation", interaction.getExplanation() != null ? interaction.getExplanation() : ""
        ));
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

    private boolean canAccessCourse(User user, Course course) {
        if (user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.TEACHER) return true;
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
