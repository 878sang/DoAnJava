package com.doan.repository;

import com.doan.entity.Homework;
import com.doan.entity.HomeworkSubmission;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface HomeworkSubmissionRepository extends JpaRepository<HomeworkSubmission, Long> {
    Optional<HomeworkSubmission> findByHomeworkAndStudent(Homework homework, User student);
    List<HomeworkSubmission> findByHomeworkOrderBySubmitTimeDesc(Homework homework);
    List<HomeworkSubmission> findByStudentOrderBySubmitTimeDesc(User student);
    long countByHomework(Homework homework);
}
