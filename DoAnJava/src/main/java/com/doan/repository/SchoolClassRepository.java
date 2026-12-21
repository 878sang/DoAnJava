package com.doan.repository;

import com.doan.entity.SchoolClass;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SchoolClassRepository extends JpaRepository<SchoolClass, Long> {
    List<SchoolClass> findByTeacherOrderByCreatedAtDesc(User teacher);
    Optional<SchoolClass> findByJoinCode(String joinCode);
    List<SchoolClass> findByStudentsContainingOrderByCreatedAtDesc(User student);
}
