package com.doan.repository;

import com.doan.entity.Course;
import com.doan.entity.CourseLesson;
import com.doan.entity.LessonProgress;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface LessonProgressRepository extends JpaRepository<LessonProgress, Long> {
    Optional<LessonProgress> findByStudentAndLesson(User student, CourseLesson lesson);
    List<LessonProgress> findByStudentAndCourse(User student, Course course);
    long countByStudentAndCourseAndCompletedTrue(User student, Course course);
    void deleteByCourse(Course course);
    void deleteByLesson(CourseLesson lesson);
}
