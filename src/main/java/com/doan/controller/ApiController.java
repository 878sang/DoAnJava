package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.GeminiAiService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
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
    private final LessonProgressRepository progressRepo;
    private final VideoInteractionRepository interactionRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final GeminiAiService geminiAiService;

    @PostMapping("/ai/chat")
    public ResponseEntity<?> aiChat(@RequestBody Map<String, Object> body) {
        String message = body.get("message") != null ? body.get("message").toString() : "";
        Long lessonId = parseLong(body.get("lessonId"));
        Long documentId = parseLong(body.get("documentId"));

        String reply = geminiAiService.ask(message, lessonId, documentId);
        return ResponseEntity.ok(Map.of("success", true, "response", reply));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<?> markNotificationsRead(HttpSession session) {
        User user = getSessionUser(session);
        if (user == null) return ResponseEntity.status(401).build();
        var list = notificationRepo.findByUserOrderByCreatedAtDesc(user);
        list.forEach(n -> n.setRead(true));
        notificationRepo.saveAll(list);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/student/lessons/{lessonId}/complete")
    public ResponseEntity<?> toggleLessonComplete(@PathVariable Long lessonId, HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(401).build();

        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();

        LessonProgress progress = progressRepo.findByStudentAndLesson(student, lesson)
                .orElse(LessonProgress.builder()
                        .student(student)
                        .course(lesson.getCourse())
                        .lesson(lesson)
                        .build());

        boolean nextState = !progress.isCompleted();
        progress.setCompleted(nextState);
        progress.setCompletedAt(nextState ? LocalDateTime.now() : null);
        progressRepo.save(progress);

        return ResponseEntity.ok(Map.of("completed", nextState));
    }

    @PostMapping("/student/lessons/{lessonId}/video-position")
    public ResponseEntity<?> updateVideoPosition(@PathVariable Long lessonId,
                                                 @RequestBody Map<String, Object> body,
                                                 HttpSession session) {
        User student = getSessionUser(session);
        if (student == null) return ResponseEntity.status(401).build();
        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();

        int pos = body.get("position") != null ? Integer.parseInt(body.get("position").toString()) : 0;
        LessonProgress progress = progressRepo.findByStudentAndLesson(student, lesson)
                .orElse(LessonProgress.builder()
                        .student(student)
                        .course(lesson.getCourse())
                        .lesson(lesson)
                        .build());
        progress.setLastPositionSeconds(pos);
        progressRepo.save(progress);
        return ResponseEntity.ok(Map.of("position", pos));
    }

    @PostMapping("/student/interactions/{interactionId}/answer")
    public ResponseEntity<?> answerVideoInteraction(@PathVariable Long interactionId,
                                                    @RequestBody Map<String, String> body) {
        VideoInteraction interaction = interactionRepo.findById(interactionId).orElse(null);
        if (interaction == null) return ResponseEntity.notFound().build();

        String selected = body.getOrDefault("answer", "").trim();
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
        if (user == null) return ResponseEntity.status(401).build();

        CourseLesson lesson = lessonRepo.findById(lessonId).orElse(null);
        if (lesson == null) return ResponseEntity.notFound().build();

        String content = body.get("content") != null ? body.get("content").toString().trim() : "";
        if (content.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "Nội dung trống"));

        Long parentId = parseLong(body.get("parentId"));
        Integer videoTs = body.get("videoTimestampSeconds") != null
                ? Integer.valueOf(body.get("videoTimestampSeconds").toString()) : null;

        LessonDiscussion parent = parentId != null ? discussionRepo.findById(parentId).orElse(null) : null;

        LessonDiscussion saved = discussionRepo.save(LessonDiscussion.builder()
                .course(lesson.getCourse())
                .lesson(lesson)
                .user(user)
                .parent(parent)
                .videoTimestampSeconds(videoTs)
                .content(content)
                .build());

        return ResponseEntity.ok(Map.of(
                "id", saved.getId(),
                "author", user.getFullName(),
                "role", user.getRole().name(),
                "content", saved.getContent()
        ));
    }

    @PostMapping("/student/attempts/{attemptId}/cheat-warning")
    public ResponseEntity<?> recordCheatWarning(@PathVariable Long attemptId) {
        ExamAttempt attempt = attemptRepo.findById(attemptId).orElse(null);
        if (attempt == null) return ResponseEntity.notFound().build();
        attempt.setCheatWarningCount(attempt.getCheatWarningCount() + 1);
        attemptRepo.save(attempt);
        return ResponseEntity.ok(Map.of("warnings", attempt.getCheatWarningCount()));
    }

    private Long parseLong(Object obj) {
        if (obj == null || obj.toString().isBlank()) return null;
        try {
            return Long.parseLong(obj.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private User getSessionUser(HttpSession session) {
        Object id = session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        if (id instanceof Long userId) {
            return userRepo.findById(userId).orElse(null);
        }
        return null;
    }
}
