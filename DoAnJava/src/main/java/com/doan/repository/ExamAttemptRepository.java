package com.doan.repository;

import com.doan.entity.Exam;
import com.doan.entity.ExamAttempt;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ExamAttemptRepository extends JpaRepository<ExamAttempt, Long> {
    List<ExamAttempt> findByStudentOrderByStartTimeDesc(User student);
    List<ExamAttempt> findByExamOrderByStartTimeDesc(Exam exam);
    long countByExamAndStudent(Exam exam, User student);
    long countByExamAndStudentAndStatusNot(Exam exam, User student, ExamAttempt.Status status);
    /** Số lượt thi chính thức đã dùng (không tính lượt đang làm và lượt ôn luyện). */
    @Query("select count(a) from ExamAttempt a where a.exam = :exam and a.student = :student " +
           "and a.status <> com.doan.entity.ExamAttempt.Status.DOING and (a.practice is null or a.practice = false)")
    long countUsedAttempts(@Param("exam") Exam exam, @Param("student") User student);

    Optional<ExamAttempt> findFirstByExamAndStudentAndStatusOrderByStartTimeDesc(Exam exam, User student, ExamAttempt.Status status);
}
