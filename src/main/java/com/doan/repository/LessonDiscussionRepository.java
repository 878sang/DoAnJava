package com.doan.repository;

import com.doan.entity.Course;
import com.doan.entity.CourseLesson;
import com.doan.entity.LessonDiscussion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface LessonDiscussionRepository extends JpaRepository<LessonDiscussion, Long> {
    List<LessonDiscussion> findByLessonAndParentIsNullOrderByPinnedDescCreatedAtDesc(CourseLesson lesson);
    void deleteByCourse(Course course);
    void deleteByLesson(CourseLesson lesson);
}
