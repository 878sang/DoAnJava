package com.doan.repository;

import com.doan.entity.Course;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CourseRepository extends JpaRepository<Course, Long> {
    List<Course> findByTeacherOrderByCreatedAtDesc(User teacher);
    List<Course> findByStatusOrderByCreatedAtDesc(Course.Status status);
    List<Course> findAllByOrderByCreatedAtDesc();
}
