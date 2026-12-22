package com.doan.repository;

import com.doan.entity.Course;
import com.doan.entity.CourseChapter;
import com.doan.entity.CourseLesson;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CourseLessonRepository extends JpaRepository<CourseLesson, Long> {
    List<CourseLesson> findByCourseOrderByPositionAsc(Course course);
    List<CourseLesson> findByChapterOrderByPositionAsc(CourseChapter chapter);
}
