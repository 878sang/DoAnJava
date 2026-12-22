package com.doan.repository;

import com.doan.entity.CourseLesson;
import com.doan.entity.Document;
import com.doan.entity.SchoolClass;
import com.doan.entity.Folder;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface DocumentRepository extends JpaRepository<Document, Long> {
    List<Document> findByTeacherOrderByCreatedAtDesc(User teacher);
    List<Document> findByLessonOrderByCreatedAtDesc(CourseLesson lesson);
    List<Document> findBySchoolClass(SchoolClass schoolClass);
    List<Document> findAllByOrderByCreatedAtDesc();
    List<Document> findByFolder(Folder folder);

    @Query("SELECT d FROM Document d LEFT JOIN d.schoolClass c LEFT JOIN c.students s " +
           "WHERE d.isPublic = true OR s = :student ORDER BY d.createdAt DESC")
    List<Document> findVisibleToStudent(@Param("student") User student);
}
