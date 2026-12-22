package com.doan.repository;

import com.doan.entity.CourseLesson;
import com.doan.entity.VideoInteraction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface VideoInteractionRepository extends JpaRepository<VideoInteraction, Long> {
    List<VideoInteraction> findByLessonOrderByTimestampSecondsAsc(CourseLesson lesson);
}
