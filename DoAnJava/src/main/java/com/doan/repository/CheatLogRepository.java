package com.doan.repository;

import com.doan.entity.CheatLog;
import com.doan.entity.ExamAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CheatLogRepository extends JpaRepository<CheatLog, Long> {
    List<CheatLog> findByAttemptOrderByCreatedAtAsc(ExamAttempt attempt);
}
