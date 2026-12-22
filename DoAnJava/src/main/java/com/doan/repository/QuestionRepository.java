package com.doan.repository;

import com.doan.entity.Exam;
import com.doan.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    List<Question> findByExamOrderByIdAsc(Exam exam);
}
