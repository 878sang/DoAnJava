package com.doan.repository;

import com.doan.entity.CourseLesson;
import com.doan.entity.User;
import com.doan.entity.VideoInteraction;
import com.doan.entity.VideoInteractionResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface VideoInteractionResponseRepository extends JpaRepository<VideoInteractionResponse, Long> {
    Optional<VideoInteractionResponse> findByInteractionAndStudent(VideoInteraction interaction, User student);
    List<VideoInteractionResponse> findByStudentAndInteractionLesson(User student, CourseLesson lesson);
    long countByInteraction(VideoInteraction interaction);
    long countByInteractionAndCorrectTrue(VideoInteraction interaction);
    void deleteByInteraction(VideoInteraction interaction);
}
