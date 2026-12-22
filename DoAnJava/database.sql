-- ==========================================================================
-- SCRIPT CƠ SỞ DỮ LIỆU LEARNX — JAVA SPRING BOOT & JPA (MYSQL / MARIADB)
-- Đồng bộ 100% với toàn bộ JPA Entities trong package com.doan.entity
-- Mật khẩu mặc định của tất cả tài khoản mẫu: 123456
-- ==========================================================================

CREATE DATABASE IF NOT EXISTS `online_exam_db`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE `online_exam_db`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS `notifications`;
DROP TABLE IF EXISTS `menus`;
DROP TABLE IF EXISTS `site_settings`;
DROP TABLE IF EXISTS `contact_feedbacks`;
DROP TABLE IF EXISTS `homework_submissions`;
DROP TABLE IF EXISTS `homeworks`;
DROP TABLE IF EXISTS `cheat_logs`;
DROP TABLE IF EXISTS `attempt_answers`;
DROP TABLE IF EXISTS `exam_attempts`;
DROP TABLE IF EXISTS `options`;
DROP TABLE IF EXISTS `questions`;
DROP TABLE IF EXISTS `exams`;
DROP TABLE IF EXISTS `documents`;
DROP TABLE IF EXISTS `lesson_discussions`;
DROP TABLE IF EXISTS `video_interactions`;
DROP TABLE IF EXISTS `lesson_progresses`;
DROP TABLE IF EXISTS `course_enrollments`;
DROP TABLE IF EXISTS `course_lessons`;
DROP TABLE IF EXISTS `course_chapters`;
DROP TABLE IF EXISTS `courses`;
DROP TABLE IF EXISTS `folders`;
DROP TABLE IF EXISTS `class_students`;
DROP TABLE IF EXISTS `classes`;
DROP TABLE IF EXISTS `users`;

SET FOREIGN_KEY_CHECKS = 1;

-- ==========================================================================
-- 1. BẢNG NGƯỜI DÙNG & LỚP HỌC
-- ==========================================================================

CREATE TABLE `users` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `full_name` VARCHAR(100) NOT NULL,
    `email` VARCHAR(100) NOT NULL UNIQUE,
    `password` VARCHAR(255) NOT NULL,
    `phone` VARCHAR(20) DEFAULT NULL,
    `birthday` DATE DEFAULT NULL,
    `address` VARCHAR(500) DEFAULT NULL,
    `role` VARCHAR(20) NOT NULL DEFAULT 'STUDENT' COMMENT 'STUDENT, TEACHER, ADMIN',
    `avatar` TEXT DEFAULT NULL,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `classes` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `class_name` VARCHAR(80) NOT NULL,
    `academic_year` VARCHAR(30) DEFAULT NULL,
    `join_code` VARCHAR(20) NOT NULL UNIQUE,
    `is_locked` TINYINT(1) NOT NULL DEFAULT 0,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_classes_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `class_students` (
    `class_id` BIGINT NOT NULL,
    `student_id` BIGINT NOT NULL,
    PRIMARY KEY (`class_id`, `student_id`),
    CONSTRAINT `fk_cs_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_cs_student` FOREIGN KEY (`student_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `folders` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `class_id` BIGINT DEFAULT NULL,
    `name` VARCHAR(255) NOT NULL,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_folders_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_folders_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 2. KHÓA HỌC, CHƯƠNG, BÀI GIẢNG VIDEO, TIẾN ĐỘ & TƯƠNG TÁC
-- ==========================================================================

CREATE TABLE `courses` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `class_id` BIGINT DEFAULT NULL,
    `subject_name` VARCHAR(100) DEFAULT NULL,
    `title` VARCHAR(255) NOT NULL,
    `description` TEXT DEFAULT NULL,
    `cover_image` TEXT DEFAULT NULL,
    `is_public` TINYINT(1) NOT NULL DEFAULT 1,
    `status` VARCHAR(20) DEFAULT 'PUBLISHED' COMMENT 'DRAFT, PUBLISHED, ARCHIVED',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_courses_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_courses_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `course_chapters` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `course_id` BIGINT NOT NULL,
    `title` VARCHAR(255) NOT NULL,
    `description` TEXT DEFAULT NULL,
    `position` INT NOT NULL DEFAULT 0,
    CONSTRAINT `fk_chapters_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `course_lessons` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `course_id` BIGINT NOT NULL,
    `chapter_id` BIGINT NOT NULL,
    `title` VARCHAR(255) NOT NULL,
    `content` TEXT DEFAULT NULL,
    `video_type` VARCHAR(20) DEFAULT 'NONE' COMMENT 'NONE, UPLOAD, YOUTUBE',
    `video_url` TEXT DEFAULT NULL,
    `duration_seconds` INT NOT NULL DEFAULT 0,
    `prevent_skip` TINYINT(1) NOT NULL DEFAULT 1,
    `position` INT NOT NULL DEFAULT 0,
    CONSTRAINT `fk_lessons_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_lessons_chapter` FOREIGN KEY (`chapter_id`) REFERENCES `course_chapters`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `course_enrollments` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `course_id` BIGINT NOT NULL,
    `student_id` BIGINT NOT NULL,
    `status` VARCHAR(20) DEFAULT 'ACTIVE',
    `enrolled_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_course_student` (`course_id`, `student_id`),
    CONSTRAINT `fk_enroll_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_enroll_student` FOREIGN KEY (`student_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `lesson_progresses` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `student_id` BIGINT NOT NULL,
    `course_id` BIGINT NOT NULL,
    `lesson_id` BIGINT NOT NULL,
    `last_position_seconds` INT NOT NULL DEFAULT 0,
    `is_completed` TINYINT(1) NOT NULL DEFAULT 0,
    `completed_at` DATETIME DEFAULT NULL,
    UNIQUE KEY `uk_student_lesson` (`student_id`, `lesson_id`),
    CONSTRAINT `fk_prog_student` FOREIGN KEY (`student_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_prog_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_prog_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `course_lessons`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `video_interactions` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `lesson_id` BIGINT NOT NULL,
    `timestamp_seconds` INT NOT NULL,
    `question` TEXT NOT NULL,
    `options_text` TEXT DEFAULT NULL COMMENT 'Các phương án cách nhau bằng dấu |',
    `correct_answer` VARCHAR(500) NOT NULL,
    `explanation` TEXT DEFAULT NULL,
    CONSTRAINT `fk_vi_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `course_lessons`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `lesson_discussions` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `course_id` BIGINT NOT NULL,
    `lesson_id` BIGINT NOT NULL,
    `user_id` BIGINT NOT NULL,
    `parent_id` BIGINT DEFAULT NULL,
    `content` TEXT NOT NULL,
    `video_timestamp_seconds` INT DEFAULT NULL,
    `is_pinned` TINYINT(1) NOT NULL DEFAULT 0,
    `is_resolved` TINYINT(1) NOT NULL DEFAULT 0,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_disc_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_disc_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `course_lessons`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_disc_user` FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_disc_parent` FOREIGN KEY (`parent_id`) REFERENCES `lesson_discussions`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 3. KHO HỌC LIỆU (DOCUMENTS)
-- ==========================================================================

CREATE TABLE `documents` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `folder_id` BIGINT DEFAULT NULL,
    `class_id` BIGINT DEFAULT NULL,
    `course_id` BIGINT DEFAULT NULL,
    `lesson_id` BIGINT DEFAULT NULL,
    `title` VARCHAR(255) NOT NULL,
    `file_url` TEXT NOT NULL,
    `file_type` VARCHAR(50) DEFAULT NULL,
    `file_size` BIGINT DEFAULT NULL,
    `is_public` TINYINT(1) NOT NULL DEFAULT 0,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_docs_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_docs_folder` FOREIGN KEY (`folder_id`) REFERENCES `folders`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_docs_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_docs_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_docs_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `course_lessons`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 4. ĐỀ THI, CÂU HỎI, ĐÁP ÁN & LƯỢT LÀM BÀI
-- ==========================================================================

CREATE TABLE `exams` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `folder_id` BIGINT DEFAULT NULL,
    `class_id` BIGINT DEFAULT NULL,
    `course_id` BIGINT DEFAULT NULL,
    `lesson_id` BIGINT DEFAULT NULL,
    `title` VARCHAR(255) NOT NULL,
    `type` VARCHAR(20) DEFAULT 'EXAM' COMMENT 'EXAM, PRACTICE',
    `max_attempts` INT NOT NULL DEFAULT 1,
    `duration` INT NOT NULL DEFAULT 45,
    `status` VARCHAR(20) DEFAULT 'PUBLISHED' COMMENT 'DRAFT, PUBLISHED, CLOSED',
    `is_strict` TINYINT(1) NOT NULL DEFAULT 0,
    `show_results` TINYINT(1) NOT NULL DEFAULT 1,
    `shuffle_questions` TINYINT(1) NOT NULL DEFAULT 0,
    `shuffle_answers` TINYINT(1) NOT NULL DEFAULT 0,
    `start_at` DATETIME DEFAULT NULL COMMENT 'Giờ mở đề',
    `end_at` DATETIME DEFAULT NULL COMMENT 'Giờ đóng đề',
    `access_code` VARCHAR(50) DEFAULT NULL COMMENT 'Mã vào thi',
    `max_cheat_warnings` INT DEFAULT 0 COMMENT 'Tự thu bài sau N lần vi phạm (0 = không)',
    `require_fullscreen` TINYINT(1) DEFAULT 0,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_exams_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_exams_folder` FOREIGN KEY (`folder_id`) REFERENCES `folders`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_exams_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_exams_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_exams_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `course_lessons`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `questions` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `exam_id` BIGINT NOT NULL,
    `content` TEXT NOT NULL,
    `explanation` TEXT DEFAULT NULL,
    `score` DOUBLE NOT NULL DEFAULT 1.0,
    `question_type` VARCHAR(20) DEFAULT 'SINGLE_CHOICE' COMMENT 'SINGLE_CHOICE, MULTI_CHOICE, TEXT',
    CONSTRAINT `fk_questions_exam` FOREIGN KEY (`exam_id`) REFERENCES `exams`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `options` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `question_id` BIGINT NOT NULL,
    `content` TEXT NOT NULL,
    `is_correct` TINYINT(1) NOT NULL DEFAULT 0,
    CONSTRAINT `fk_options_question` FOREIGN KEY (`question_id`) REFERENCES `questions`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `exam_attempts` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `exam_id` BIGINT NOT NULL,
    `student_id` BIGINT NOT NULL,
    `start_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `submit_time` DATETIME DEFAULT NULL,
    `total_score` DOUBLE NOT NULL DEFAULT 0.0,
    `max_possible_score` DOUBLE NOT NULL DEFAULT 10.0,
    `status` VARCHAR(20) DEFAULT 'DOING' COMMENT 'DOING, SUBMITTED, GRADED',
    `cheat_warning_count` INT NOT NULL DEFAULT 0,
    `deadline` DATETIME DEFAULT NULL COMMENT 'Hạn nộp tính phía máy chủ',
    `question_order` TEXT DEFAULT NULL,
    `option_order` TEXT DEFAULT NULL,
    `draft_answers` TEXT DEFAULT NULL COMMENT 'Bài làm tự lưu',
    `last_saved_at` DATETIME DEFAULT NULL,
    `session_token` VARCHAR(64) DEFAULT NULL,
    `submit_reason` VARCHAR(20) DEFAULT NULL COMMENT 'NORMAL, TIMEOUT, CHEAT, TEACHER, PRACTICE',
    `ip_address` VARCHAR(64) DEFAULT NULL,
    `user_agent` VARCHAR(300) DEFAULT NULL,
    `is_practice` TINYINT(1) DEFAULT 0,
    CONSTRAINT `fk_attempts_exam` FOREIGN KEY (`exam_id`) REFERENCES `exams`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_attempts_student` FOREIGN KEY (`student_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `attempt_answers` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `attempt_id` BIGINT NOT NULL,
    `question_id` BIGINT NOT NULL,
    `selected_option_id` BIGINT DEFAULT NULL,
    `selected_option_ids` VARCHAR(500) DEFAULT NULL,
    `text_answer` TEXT DEFAULT NULL,
    `achieved_score` DOUBLE NOT NULL DEFAULT 0.0,
    CONSTRAINT `fk_aa_attempt` FOREIGN KEY (`attempt_id`) REFERENCES `exam_attempts`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_aa_question` FOREIGN KEY (`question_id`) REFERENCES `questions`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_aa_option` FOREIGN KEY (`selected_option_id`) REFERENCES `options`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `cheat_logs` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `attempt_id` BIGINT NOT NULL,
    `event_type` VARCHAR(40) NOT NULL COMMENT 'TAB_HIDDEN, WINDOW_BLUR, EXIT_FULLSCREEN, COPY, PASTE, RIGHT_CLICK, DEVTOOLS, PRINT_SCREEN, MULTI_TAB',
    `detail` VARCHAR(500) DEFAULT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_cheat_attempt` FOREIGN KEY (`attempt_id`) REFERENCES `exam_attempts`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 5. BÀI TẬP VỀ NHÀ & BÀI NỘP
-- ==========================================================================

CREATE TABLE `homeworks` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `teacher_id` BIGINT NOT NULL,
    `class_id` BIGINT DEFAULT NULL,
    `title` VARCHAR(255) NOT NULL,
    `description` TEXT DEFAULT NULL,
    `submission_mode` VARCHAR(20) NOT NULL DEFAULT 'file' COMMENT 'file, answers',
    `question_count` INT DEFAULT NULL,
    `answer_key` TEXT DEFAULT NULL,
    `show_answer_to_students` TINYINT(1) NOT NULL DEFAULT 1,
    `deadline` DATETIME DEFAULT NULL,
    `attachment_url` TEXT DEFAULT NULL,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_hw_teacher` FOREIGN KEY (`teacher_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_hw_class` FOREIGN KEY (`class_id`) REFERENCES `classes`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `homework_submissions` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `homework_id` BIGINT NOT NULL,
    `student_id` BIGINT NOT NULL,
    `content` TEXT DEFAULT NULL,
    `answers` TEXT DEFAULT NULL,
    `file_url` TEXT DEFAULT NULL,
    `score` DOUBLE DEFAULT NULL,
    `teacher_feedback` TEXT DEFAULT NULL,
    `submit_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_hws_homework` FOREIGN KEY (`homework_id`) REFERENCES `homeworks`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_hws_student` FOREIGN KEY (`student_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 6. LIÊN HỆ, THÔNG BÁO, MENU ĐỘNG & CÀI ĐẶT HỆ THỐNG
-- ==========================================================================

CREATE TABLE `contact_feedbacks` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT DEFAULT NULL,
    `name` VARCHAR(255) NOT NULL,
    `email` VARCHAR(255) NOT NULL,
    `phone` VARCHAR(20) DEFAULT NULL,
    `subject` VARCHAR(255) NOT NULL,
    `message` TEXT NOT NULL,
    `status` VARCHAR(30) DEFAULT 'pending',
    `admin_notes` TEXT DEFAULT NULL,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_cf_user` FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `site_settings` (
    `setting_key` VARCHAR(100) PRIMARY KEY,
    `setting_value` TEXT DEFAULT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `menus` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `title` VARCHAR(100) NOT NULL,
    `url` VARCHAR(255) NOT NULL,
    `icon` VARCHAR(50) NOT NULL DEFAULT 'circle',
    `sort_order` INT NOT NULL DEFAULT 0,
    `is_active` TINYINT(1) NOT NULL DEFAULT 1,
    `role` VARCHAR(20) NOT NULL DEFAULT 'STUDENT'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `notifications` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT NOT NULL,
    `sender_id` BIGINT DEFAULT NULL,
    `course_id` BIGINT DEFAULT NULL,
    `type` VARCHAR(40) DEFAULT 'SYSTEM',
    `title` VARCHAR(255) NOT NULL,
    `message` TEXT DEFAULT NULL,
    `link` VARCHAR(255) DEFAULT NULL,
    `is_read` TINYINT(1) NOT NULL DEFAULT 0,
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT `fk_notif_user` FOREIGN KEY (`user_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_notif_sender` FOREIGN KEY (`sender_id`) REFERENCES `users`(`id`) ON DELETE SET NULL,
    CONSTRAINT `fk_notif_course` FOREIGN KEY (`course_id`) REFERENCES `courses`(`id`) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ==========================================================================
-- 7. DỮ LIỆU KHỞI TẠO MẪU (SEED DATA)
-- ==========================================================================

-- Cài đặt hệ thống
INSERT INTO `site_settings` (`setting_key`, `setting_value`) VALUES
('site_name', 'LearnX'),
('site_tagline', 'Hệ thống Học tập & Thi trực tuyến'),
('primary_color', '#18181B'),
('secondary_color', '#2563EB'),
('logo_url', ''),
('gemini_api_key', '');

-- Menu điều hướng động cho Học sinh & Giáo viên
INSERT INTO `menus` (`title`, `url`, `icon`, `sort_order`, `is_active`, `role`) VALUES
('Khóa học & Video', '/student/courses', 'play-square', 0, 1, 'STUDENT'),
('Kỳ thi & Ôn luyện', '/student/exams', 'file-check-2', 1, 1, 'STUDENT'),
('Bài tập về nhà', '/student/homeworks', 'clipboard-list', 2, 1, 'STUDENT'),
('Lớp học của tôi', '/student/classes', 'users', 3, 1, 'STUDENT'),
('Kho học liệu', '/student/documents', 'book-open', 4, 1, 'STUDENT'),
('Kết quả & Thống kê', '/student/stats', 'bar-chart-3', 5, 1, 'STUDENT'),
('Thông báo', '/notifications', 'bell', 6, 1, 'STUDENT'),
('Tổng quan', '/teacher/dashboard', 'layout-grid', 0, 1, 'TEACHER'),
('Khóa học & Video', '/teacher/courses', 'play-square', 1, 1, 'TEACHER'),
('Đề thi & Ôn luyện', '/teacher/exams', 'file-check-2', 2, 1, 'TEACHER'),
('Bài tập về nhà', '/teacher/homeworks', 'clipboard-list', 3, 1, 'TEACHER'),
('Lớp & Học sinh', '/teacher/classes', 'users', 4, 1, 'TEACHER'),
('Kho học liệu', '/teacher/documents', 'folder-open', 5, 1, 'TEACHER'),
('Thông báo', '/notifications', 'bell', 6, 1, 'TEACHER');

-- Tài khoản mẫu (Mật khẩu chung: 123456)
INSERT INTO `users` (`id`, `full_name`, `email`, `password`, `phone`, `role`, `created_at`) VALUES
(1, 'Quản trị viên Hệ thống', 'admin@learnx.edu.vn', '8a7cd6843faced59b67b9c01f6f1126985ad85626b97569388fc8725fcbe4210', '0901000001', 'ADMIN', NOW()),
(2, 'TS. Nguyễn Văn An', 'teacher@learnx.edu.vn', '8a7cd6843faced59b67b9c01f6f1126985ad85626b97569388fc8725fcbe4210', '0902000002', 'TEACHER', NOW()),
(3, 'Trần Minh Anh', 'student@learnx.edu.vn', '8a7cd6843faced59b67b9c01f6f1126985ad85626b97569388fc8725fcbe4210', '0903000003', 'STUDENT', NOW()),
(4, 'Lê Hoàng Nam', 'nam.lh@learnx.edu.vn', '8a7cd6843faced59b67b9c01f6f1126985ad85626b97569388fc8725fcbe4210', '0903000004', 'STUDENT', NOW());

-- Lớp học mẫu
INSERT INTO `classes` (`id`, `teacher_id`, `class_name`, `academic_year`, `join_code`, `is_locked`, `created_at`) VALUES
(1, 2, 'CNTT K20 - Lập trình Java', '2026 - 2027', 'JAVA2026', 0, NOW()),
(2, 2, 'CNTT K20 - Cơ sở dữ liệu', '2026 - 2027', 'CSDL2026', 0, NOW());

INSERT INTO `class_students` (`class_id`, `student_id`) VALUES
(1, 3), (1, 4), (2, 3);

-- Khóa học, Chương & Bài giảng Video
INSERT INTO `courses` (`id`, `teacher_id`, `class_id`, `subject_name`, `title`, `description`, `is_public`, `status`, `created_at`) VALUES
(1, 2, 1, 'Lập trình Web Java', 'Spring Boot 4 & Thymeleaf Thực chiến', 'Xây dựng ứng dụng web hoàn chỉnh từ JPA, Spring MVC đến giao diện Thymeleaf hiện đại.', 1, 'PUBLISHED', NOW()),
(2, 2, 2, 'Cơ sở dữ liệu', 'Thiết kế & Tối ưu SQL nâng cao', 'Thực hành thiết kế ERD, chuẩn hóa dữ liệu và tối ưu hóa chỉ mục Index.', 1, 'PUBLISHED', NOW());

INSERT INTO `course_chapters` (`id`, `course_id`, `title`, `position`) VALUES
(1, 1, 'Chương 1: Kiến trúc Spring MVC & JPA', 1),
(2, 1, 'Chương 2: Thymeleaf & Bảo mật phiên làm việc', 2),
(3, 2, 'Chương 1: Mô hình quan hệ & Chuẩn hóa', 1);

INSERT INTO `course_lessons` (`id`, `course_id`, `chapter_id`, `title`, `content`, `video_type`, `video_url`, `duration_seconds`, `prevent_skip`, `position`) VALUES
(1, 1, 1, 'Bài 1: Tổng quan Spring Boot & Dependency Injection', 'Tìm hiểu cách Spring IoC Container quản lý Bean, cấu trúc 3 tầng Controller - Service - Repository và cấu hình JPA với Hibernate.', 'YOUTUBE', 'https://www.youtube.com/watch?v=9SGDpanrc8U', 720, 1, 1),
(2, 1, 1, 'Bài 2: Thiết kế Entity & Spring Data JPA', 'Cách ánh xạ quan hệ OneToMany, ManyToOne, ManyToMany và viết truy vấn tối ưu với JpaRepository.', 'YOUTUBE', 'https://www.youtube.com/watch?v=8SGI_XS5OPw', 840, 0, 2),
(3, 1, 2, 'Bài 3: Tái sử dụng giao diện với Thymeleaf Fragments', 'Tách header, sidebar, footer thành các fragment chuẩn và truyền tham số động từ Controller.', 'YOUTUBE', 'https://www.youtube.com/watch?v=vtPkZShrvXQ', 600, 0, 1),
(4, 2, 3, 'Bài 1: Khóa chính, Khóa ngoại và Ràng buộc toàn vẹn', 'Tìm hiểu các loại khóa và cách đảm bảo tính toàn vẹn tham chiếu trong hệ quản trị CSDL.', 'YOUTUBE', 'https://www.youtube.com/watch?v=HXV3zeQKqGY', 680, 0, 1);

INSERT INTO `course_enrollments` (`course_id`, `student_id`, `status`, `enrolled_at`) VALUES
(1, 3, 'ACTIVE', NOW());

INSERT INTO `video_interactions` (`lesson_id`, `timestamp_seconds`, `question`, `options_text`, `correct_answer`, `explanation`) VALUES
(1, 15, 'Annotation nào đánh dấu một lớp là tầng xử lý HTTP Request trong Spring MVC?', '@Repository|@Controller|@Entity|@Configuration', '@Controller', '@Controller (hoặc @RestController) dùng để tiếp nhận và điều hướng các HTTP Request.');

INSERT INTO `lesson_discussions` (`id`, `course_id`, `lesson_id`, `user_id`, `parent_id`, `content`, `video_timestamp_seconds`, `is_pinned`, `is_resolved`, `created_at`) VALUES
(1, 1, 1, 3, NULL, 'Thầy cho em hỏi khi nào nên dùng FetchType.LAZY thay cho EAGER trong JPA ạ?', 125, 1, 1, NOW()),
(2, 1, 1, 2, 1, 'Em nên mặc định dùng LAZY cho các quan hệ @OneToMany và @ManyToOne để tránh lỗi N+1 query nhé.', NULL, 0, 0, NOW());

-- Thư mục & Học liệu
INSERT INTO `folders` (`id`, `teacher_id`, `class_id`, `name`, `created_at`) VALUES
(1, 2, 1, 'Bài giảng Spring Boot', NOW()),
(2, 2, NULL, 'Đề cương ôn tập', NOW());

INSERT INTO `documents` (`teacher_id`, `folder_id`, `class_id`, `course_id`, `lesson_id`, `title`, `file_url`, `file_type`, `file_size`, `is_public`, `created_at`) VALUES
(2, 1, 1, 1, 1, 'Giáo trình Spring Boot & Thymeleaf Toàn tập.pdf', 'https://docs.spring.io/spring-boot/index.html', 'PDF', 4915200, 1, NOW()),
(2, 2, 1, NULL, NULL, 'Đề cương ôn tập Lập trình Hướng đối tượng.docx', 'https://spring.io/guides', 'WORD', 1433600, 1, NOW()),
(2, 1, 2, NULL, NULL, 'Slide Chuẩn hóa Cơ sở dữ liệu 3NF & BCNF.pptx', 'https://www.postgresql.org/docs/', 'SLIDE', 6291456, 1, NOW()),
(2, NULL, 1, NULL, NULL, 'Bảng phân công nhóm Đồ án Chuyên ngành.xlsx', 'https://spring.io', 'EXCEL', 524288, 0, NOW());

-- Đề thi, Câu hỏi & Phương án
INSERT INTO `exams` (`id`, `teacher_id`, `class_id`, `course_id`, `lesson_id`, `title`, `type`, `max_attempts`, `duration`, `status`, `is_strict`, `show_results`, `shuffle_questions`, `shuffle_answers`, `created_at`) VALUES
(1, 2, 1, 1, 1, 'Kiểm tra giữa kỳ — Java Spring Boot & JPA', 'EXAM', 2, 30, 'PUBLISHED', 1, 1, 1, 0, NOW()),
(2, 2, 2, NULL, NULL, 'Ôn luyện nhanh: SQL & Chuẩn hóa CSDL', 'PRACTICE', 5, 15, 'PUBLISHED', 0, 1, 0, 0, NOW());

INSERT INTO `questions` (`id`, `exam_id`, `content`, `explanation`, `score`, `question_type`) VALUES
(1, 1, 'Annotation nào được dùng để tiêm phụ thuộc (Dependency Injection) trong Spring?', '@Autowired hoặc tiêm qua constructor là cách chuẩn trong Spring.', 2.5, 'SINGLE_CHOICE'),
(2, 1, 'Trong Thymeleaf, thuộc tính nào dùng để lặp qua một danh sách phần tử?', 'th:each dùng để duyệt qua Collection/List trong template Thymeleaf.', 2.5, 'SINGLE_CHOICE'),
(3, 1, 'Chọn các HTTP Method chuẩn thường dùng trong RESTful API:', 'GET, POST, PUT, DELETE là 4 phương thức CRUD phổ biến nhất.', 2.5, 'MULTI_CHOICE'),
(4, 1, 'Interface nào trong Spring Data JPA cung cấp sẵn các phương thức CRUD và phân trang?', 'JpaRepository kế thừa ListCrudRepository và PagingAndSortingRepository.', 2.5, 'SINGLE_CHOICE'),
(5, 2, 'Câu lệnh SQL nào dùng để lọc dữ liệu sau khi đã gom nhóm bằng GROUP BY?', 'HAVING dùng để đặt điều kiện lọc trên các nhóm dữ liệu sau GROUP BY.', 10.0, 'SINGLE_CHOICE');

INSERT INTO `options` (`question_id`, `content`, `is_correct`) VALUES
(1, '@Autowired', 1), (1, '@Table', 0), (1, '@Entity', 0), (1, '@RequestParam', 0),
(2, 'th:for', 0), (2, 'th:each', 1), (2, 'th:loop', 0), (2, 'th:repeat', 0),
(3, 'GET', 1), (3, 'POST', 1), (3, 'FETCH', 0), (3, 'DELETE', 1),
(4, 'JpaRepository', 1), (4, 'EntityManagerFactory', 0), (4, 'JdbcDriver', 0), (4, 'RestTemplate', 0),
(5, 'WHERE', 0), (5, 'HAVING', 1), (5, 'ORDER BY', 0), (5, 'DISTINCT', 0);

-- Bài tập về nhà
INSERT INTO `homeworks` (`teacher_id`, `class_id`, `title`, `description`, `submission_mode`, `question_count`, `answer_key`, `show_answer_to_students`, `deadline`, `created_at`) VALUES
(2, 1, 'Bài tập tuần 4: Xây dựng CRUD Quản lý Sinh viên với Spring Boot', 'Hoàn thiện chức năng thêm, sửa, xóa và tìm kiếm sinh viên sử dụng Spring Data JPA + Thymeleaf.', 'file', NULL, NULL, 1, DATE_ADD(NOW(), INTERVAL 5 DAY), NOW()),
(2, 1, 'Phiếu trắc nghiệm nhanh: Ôn tập Annotation Spring MVC (5 câu)', 'Điền đáp án A, B, C hoặc D cho 5 câu hỏi. Hệ thống tự động chấm điểm ngay sau khi nộp.', 'answers', 5, 'A,B,C,D,A', 1, DATE_ADD(NOW(), INTERVAL 4 DAY), NOW()),
(2, 2, 'Bài tập thực hành: Thiết kế sơ đồ ERD Hệ thống Thư viện', 'Vẽ sơ đồ ERD đầy đủ các thực thể, khóa chính, khóa ngoại và xuất file PDF nộp trước hạn.', 'file', NULL, NULL, 1, DATE_ADD(NOW(), INTERVAL 3 DAY), NOW());

-- Thông báo
INSERT INTO `notifications` (`user_id`, `sender_id`, `type`, `title`, `message`, `link`, `is_read`, `created_at`) VALUES
(3, 2, 'EXAM', 'Đề thi mới: Kiểm tra giữa kỳ Java Spring Boot', 'TS. Nguyễn Văn An đã mở đề thi cho lớp CNTT K20.', '/student/exams', 0, NOW()),
(3, 2, 'HOMEWORK', 'Phiếu bài tập trắc nghiệm mới', 'Phiếu trắc nghiệm nhanh: Ôn tập Annotation Spring MVC (5 câu).', '/student/homeworks', 0, NOW()),
(2, 3, 'DISCUSSION', 'Thảo luận mới trong bài giảng', 'Trần Minh Anh đã đặt câu hỏi tại Bài 1.', '/teacher/courses/1', 0, NOW()),
(1, NULL, 'SYSTEM', 'Hệ thống LearnX đã sẵn sàng', 'Dữ liệu khởi tạo mẫu đã được nạp thành công.', '/admin/dashboard', 0, NOW());
