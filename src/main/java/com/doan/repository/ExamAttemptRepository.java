package com.doan.repository;

import com.doan.entity.Exam;
import com.doan.entity.ExamAttempt;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> {
    List<ExamAttempt> findByStudentOrderByStartTimeDesc(User student);
    List<ExamAttempt> findByExamOrderByStartTimeDesc(Exam exam);
    long countByExamAndStudent(Exam exam, User student);
    long countByExamAndStudentAndStatusNot(Exam exam, User student, ExamAttempt.Status status);
}
