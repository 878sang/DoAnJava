package com.doan.repository;

import com.doan.entity.Homework;
import com.doan.entity.SchoolClass;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HomeworkRepository extends JpaRepository<Homework, Long> {
    List<Homework> findByTeacherOrderByCreatedAtDesc(User teacher);
    List<Homework> findBySchoolClassOrderByCreatedAtDesc(SchoolClass schoolClass);
    List<Homework> findAllByOrderByCreatedAtDesc();
}
