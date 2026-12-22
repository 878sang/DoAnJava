package com.doan.repository;

import com.doan.entity.Course;
import com.doan.entity.CourseEnrollment;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CourseEnrollmentRepository extends JpaRepository<CourseEnrollment, Long> {
    boolean existsByCourseAndStudent(Course course, User student);
    Optional<CourseEnrollment> findByCourseAndStudent(Course course, User student);
    long countByCourse(Course course);
    List<CourseEnrollment> findByStudent(User student);
    List<CourseEnrollment> findByCourseOrderByEnrolledAtDesc(Course course);
    void deleteByCourse(Course course);
}
