package com.doan.repository;

import com.doan.entity.CourseLesson;
import com.doan.entity.Exam;
import com.doan.entity.SchoolClass;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExamRepository extends JpaRepository<Exam, Long> {
    List<Exam> findByTeacherOrderByCreatedAtDesc(User teacher);
    List<Exam> findByLessonOrderByCreatedAtDesc(CourseLesson lesson);
    List<Exam> findBySchoolClassOrderByCreatedAtDesc(SchoolClass schoolClass);
    List<Exam> findByStatusOrderByCreatedAtDesc(Exam.Status status);
    List<Exam> findAllByOrderByCreatedAtDesc();
}
