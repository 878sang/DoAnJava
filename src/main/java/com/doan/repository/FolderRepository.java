package com.doan.repository;

import com.doan.entity.Folder;
import com.doan.entity.SchoolClass;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FolderRepository extends JpaRepository<Folder, Long> {
    List<Folder> findByTeacherOrderByNameAsc(User teacher);
    List<Folder> findBySchoolClass(SchoolClass schoolClass);
}
