package com.doan.repository;

import com.doan.entity.AppNotification;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AppNotificationRepository extends JpaRepository<AppNotification, Long> {
    List<AppNotification> findTop10ByUserOrderByCreatedAtDesc(User user);
    List<AppNotification> findByUserOrderByCreatedAtDesc(User user);
    List<AppNotification> findBySenderOrderByCreatedAtDesc(User sender);
    List<AppNotification> findBySenderIsNotNullOrderByCreatedAtDesc();
    long countByUserAndReadFalse(User user);
    long deleteByUserAndReadTrue(User user);
}
