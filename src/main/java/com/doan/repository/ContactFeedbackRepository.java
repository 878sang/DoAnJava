package com.doan.repository;

import com.doan.entity.ContactFeedback;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ContactFeedbackRepository extends JpaRepository<ContactFeedback, Long> {
    List<ContactFeedback> findAllByOrderByCreatedAtDesc();
    List<ContactFeedback> findByStatusOrderByCreatedAtDesc(String status);
    List<ContactFeedback> findByUserOrderByCreatedAtDesc(User user);
    long countByStatus(String status);
}
