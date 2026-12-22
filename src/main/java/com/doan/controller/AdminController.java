package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.config.DataInitializer;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.util.PasswordUtil;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserRepository userRepo;
    private final SchoolClassRepository classRepo;
    private final CourseRepository courseRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final LessonProgressRepository progressRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final VideoInteractionRepository interactionRepo;
    private final VideoInteractionResponseRepository interactionResponseRepo;
    private final ExamRepository examRepo;
    private final ExamAttemptRepository attemptRepo;
    private final HomeworkRepository homeworkRepo;
    private final DocumentRepository docRepo;
    private final FolderRepository folderRepo;
    private final ContactFeedbackRepository feedbackRepo;
    private final SiteSettingRepository settingRepo;
    private final NavMenuRepository navMenuRepo;
    private final AppNotificationRepository notificationRepo;

    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    public String dashboard(Model model) {
        model.addAttribute("totalUsers", userRepo.count());
        model.addAttribute("studentCount", userRepo.countByRole(User.Role.STUDENT));
        model.addAttribute("teacherCount", userRepo.countByRole(User.Role.TEACHER));
        model.addAttribute("classCount", classRepo.count());
        model.addAttribute("courseCount", courseRepo.count());
        model.addAttribute("examCount", examRepo.count());
        model.addAttribute("homeworkCount", homeworkRepo.count());
        model.addAttribute("docCount", docRepo.count());
        model.addAttribute("pendingFeedbackCount", feedbackRepo.countByStatus("pending"));
        model.addAttribute("recentUsers", userRepo.findAll().stream().limit(6).toList());
        return "admin/dashboard";
    }

    // ==================== 1. QUẢN LÝ NGƯỜI DÙNG (THÊM / SỬA / XÓA / TÌM KIẾM) ====================

    @GetMapping("/users")
    public String users(@RequestParam(required = false) String role,
                        @RequestParam(required = false) String q,
                        Model model) {
        List<User> list = (role != null && !role.isBlank() && !"ALL".equals(role))
                ? userRepo.findByRole(User.Role.valueOf(role))
                : userRepo.findAll();
        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            list = list.stream()
                    .filter(u -> u.getFullName().toLowerCase().contains(kw) || u.getEmail().toLowerCase().contains(kw))
                    .toList();
        }
        model.addAttribute("users", list);
        model.addAttribute("selectedRole", role != null ? role : "ALL");
        model.addAttribute("q", q);
        return "admin/users";
    }

    @PostMapping("/users")
    public String createUser(@RequestParam String fullName,
                             @RequestParam String email,
                             @RequestParam String password,
                             @RequestParam String role,
                             RedirectAttributes ra) {
        String cleanEmail = email.trim().toLowerCase();
        if (userRepo.existsByEmail(cleanEmail)) {
            ra.addFlashAttribute("errorMessage", "Email đã tồn tại trong hệ thống.");
            return "redirect:/admin/users";
        }
        userRepo.save(User.builder()
                .fullName(fullName.trim())
                .email(cleanEmail)
                .password(PasswordUtil.hash(password))
                .role(User.Role.valueOf(role))
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm người dùng mới.");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/update")
    public String updateUser(@PathVariable Long id,
                             @RequestParam String fullName,
                             @RequestParam String role,
                             @RequestParam(required = false) String newPassword,
                             RedirectAttributes ra) {
        User u = userRepo.findById(id).orElseThrow();
        u.setFullName(fullName.trim());
        u.setRole(User.Role.valueOf(role));
        if (newPassword != null && !newPassword.isBlank()) {
            u.setPassword(PasswordUtil.hash(newPassword.trim()));
        }
        userRepo.save(u);
        ra.addFlashAttribute("successMessage", "Đã cập nhật người dùng " + u.getFullName() + ".");
        return "redirect:/admin/users";
    }

    @PostMapping("/users/{id}/delete")
    public String deleteUser(@PathVariable Long id, RedirectAttributes ra) {
        userRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa tài khoản người dùng.");
        return "redirect:/admin/users";
    }

    // ==================== 2. LỚP HỌC, KHÓA HỌC, ĐỀ THI, BÀI TẬP, TÀI LIỆU ====================

    @GetMapping("/classes")
    @Transactional(readOnly = true)
    public String classes(Model model) {
        model.addAttribute("classes", classRepo.findAll());
        return "admin/classes";
    }

    @GetMapping("/classes/{id}")
    @Transactional(readOnly = true)
    public String classDetail(@PathVariable Long id, Model model, RedirectAttributes ra) {
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/admin/classes";
        }
        model.addAttribute("schoolClass", cls);
        model.addAttribute("classExams", examRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        model.addAttribute("classHomeworks", homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        return "admin/class-detail";
    }

    @PostMapping("/classes/{id}/delete")
    @Transactional
    public String deleteClass(@PathVariable Long id, RedirectAttributes ra) {
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/admin/classes";
        }
        String className = cls.getClassName();
        int studentCount = cls.getStudents().size();
        List<Homework> linkedHomeworks = homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Homework hw : linkedHomeworks) hw.setSchoolClass(null);
        homeworkRepo.saveAll(linkedHomeworks);

        List<Exam> linkedExams = examRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Exam exam : linkedExams) exam.setSchoolClass(null);
        examRepo.saveAll(linkedExams);

        List<Course> linkedCourses = courseRepo.findBySchoolClass(cls);
        for (Course course : linkedCourses) course.setSchoolClass(null);
        courseRepo.saveAll(linkedCourses);

        List<Document> linkedDocs = docRepo.findBySchoolClass(cls);
        for (Document doc : linkedDocs) doc.setSchoolClass(null);
        docRepo.saveAll(linkedDocs);

        List<Folder> linkedFolders = folderRepo.findBySchoolClass(cls);
        for (Folder folder : linkedFolders) folder.setSchoolClass(null);
        folderRepo.saveAll(linkedFolders);

        cls.getStudents().clear();
        classRepo.saveAndFlush(cls);
        classRepo.delete(cls);

        if (studentCount > 0 || !linkedHomeworks.isEmpty()) {
            ra.addFlashAttribute("warningMessage",
                    "Đã xóa lớp học \"" + className + "\" (đã gỡ " + studentCount
                            + " học sinh khỏi lớp và giữ lại " + linkedHomeworks.size()
                            + " bài tập ở chế độ chung).");
        } else {
            ra.addFlashAttribute("warningMessage", "Đã xóa lớp học \"" + className + "\".");
        }
        return "redirect:/admin/classes";
    }

    @GetMapping("/courses")
    @Transactional(readOnly = true)
    public String courses(Model model) {
        model.addAttribute("courses", courseRepo.findAllByOrderByCreatedAtDesc());
        return "admin/courses";
    }

    @PostMapping("/courses/{id}/delete")
    @Transactional
    public String deleteCourse(@PathVariable Long id, RedirectAttributes ra) {
        Course course = courseRepo.findById(id).orElse(null);
        if (course == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy khóa học.");
            return "redirect:/admin/courses";
        }
        for (CourseLesson ls : lessonRepo.findByCourseOrderByPositionAsc(course)) {
            List<VideoInteraction> interactions = interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls);
            for (VideoInteraction vi : interactions) {
                interactionResponseRepo.deleteByInteraction(vi);
            }
            interactionResponseRepo.flush();
            if (!interactions.isEmpty()) {
                interactionRepo.deleteAll(interactions);
                interactionRepo.flush();
            }
            progressRepo.deleteByLesson(ls);
            discussionRepo.deleteByLesson(ls);
        }
        progressRepo.deleteByCourse(course);
        discussionRepo.deleteByCourse(course);
        enrollmentRepo.deleteByCourse(course);
        for (Document doc : docRepo.findAll()) {
            if (doc.getCourse() != null && doc.getCourse().getId().equals(id)) {
                doc.setCourse(null);
                doc.setLesson(null);
                docRepo.save(doc);
            }
        }
        for (Exam exam : examRepo.findAll()) {
            if (exam.getCourse() != null && exam.getCourse().getId().equals(id)) {
                exam.setCourse(null);
                exam.setLesson(null);
                examRepo.save(exam);
            }
        }
        for (Homework hw : homeworkRepo.findAll()) {
            boolean dirty = false;
            if (hw.getCourse() != null && hw.getCourse().getId().equals(id)) {
                hw.setCourse(null);
                dirty = true;
            }
            if (hw.getChapter() != null && hw.getChapter().getCourse() != null && hw.getChapter().getCourse().getId().equals(id)) {
                hw.setChapter(null);
                dirty = true;
            }
            if (hw.getLesson() != null && hw.getLesson().getCourse() != null && hw.getLesson().getCourse().getId().equals(id)) {
                hw.setLesson(null);
                dirty = true;
            }
            if (dirty) homeworkRepo.save(hw);
        }
        progressRepo.flush();
        discussionRepo.flush();
        enrollmentRepo.flush();
        String title = course.getTitle();
        courseRepo.delete(course);
        ra.addFlashAttribute("warningMessage", "Đã xóa khóa học \"" + title + "\".");
        return "redirect:/admin/courses";
    }

    @GetMapping("/exams")
    @Transactional(readOnly = true)
    public String exams(Model model) {
        model.addAttribute("exams", examRepo.findAllByOrderByCreatedAtDesc());
        return "admin/exams";
    }

    @GetMapping("/exams/{id}")
    @Transactional(readOnly = true)
    public String examDetail(@PathVariable Long id, Model model) {
        Exam exam = examRepo.findById(id).orElseThrow();
        model.addAttribute("exam", exam);
        model.addAttribute("attempts", attemptRepo.findByExamOrderByStartTimeDesc(exam));
        return "admin/exam-detail";
    }

    @PostMapping("/exams/{id}/delete")
    @Transactional
    public String deleteExam(@PathVariable Long id, RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElse(null);
        if (exam == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy đề thi.");
            return "redirect:/admin/exams";
        }
        List<ExamAttempt> attempts = attemptRepo.findByExamOrderByStartTimeDesc(exam);
        if (!attempts.isEmpty()) {
            attemptRepo.deleteAll(attempts);
            attemptRepo.flush();
        }
        String title = exam.getTitle();
        examRepo.delete(exam);
        ra.addFlashAttribute("warningMessage", "Đã xóa đề thi \"" + title + "\".");
        return "redirect:/admin/exams";
    }

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(Model model) {
        model.addAttribute("homeworks", homeworkRepo.findAllByOrderByCreatedAtDesc());
        return "admin/homeworks";
    }

    @PostMapping("/homeworks/{id}/delete")
    public String deleteHomework(@PathVariable Long id, RedirectAttributes ra) {
        homeworkRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài tập.");
        return "redirect:/admin/homeworks";
    }

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(Model model) {
        model.addAttribute("documents", docRepo.findAllByOrderByCreatedAtDesc());
        return "admin/documents";
    }

    @PostMapping("/documents/{id}/delete")
    public String deleteDocument(@PathVariable Long id, RedirectAttributes ra) {
        docRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa tài liệu.");
        return "redirect:/admin/documents";
    }

    // ==================== 3. MENU BUILDER (QUẢN LÝ MENU ĐỘNG) ====================

    @GetMapping("/menus")
    public String menus(Model model) {
        model.addAttribute("menus", navMenuRepo.findAllByOrderByRoleAscSortOrderAsc());
        return "admin/menus";
    }

    @PostMapping("/menus")
    public String createMenu(@RequestParam String title,
                             @RequestParam String url,
                             @RequestParam(defaultValue = "circle") String icon,
                             @RequestParam(defaultValue = "0") int sortOrder,
                             @RequestParam String role,
                             RedirectAttributes ra) {
        navMenuRepo.save(NavMenu.builder()
                .title(title.trim())
                .url(url.trim())
                .icon(icon.trim())
                .sortOrder(sortOrder)
                .role(User.Role.valueOf(role))
                .active(true)
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm mục menu mới.");
        return "redirect:/admin/menus";
    }

    @PostMapping("/menus/{id}/update")
    public String updateMenu(@PathVariable Long id,
                             @RequestParam String title,
                             @RequestParam String url,
                             @RequestParam(defaultValue = "circle") String icon,
                             @RequestParam(defaultValue = "0") int sortOrder,
                             @RequestParam String role,
                             RedirectAttributes ra) {
        NavMenu m = navMenuRepo.findById(id).orElseThrow();
        m.setTitle(title.trim());
        m.setUrl(url.trim());
        m.setIcon(icon != null && !icon.isBlank() ? icon.trim() : "circle");
        m.setSortOrder(sortOrder);
        m.setRole(User.Role.valueOf(role));
        navMenuRepo.save(m);
        ra.addFlashAttribute("successMessage", "Đã cập nhật mục menu \"" + m.getTitle() + "\".");
        return "redirect:/admin/menus";
    }

    @PostMapping("/menus/{id}/move")
    @Transactional
    public String moveMenu(@PathVariable Long id, @RequestParam String direction) {
        NavMenu target = navMenuRepo.findById(id).orElseThrow();
        List<NavMenu> sameRole = new java.util.ArrayList<>(
                navMenuRepo.findAllByOrderByRoleAscSortOrderAsc().stream()
                        .filter(m -> m.getRole() == target.getRole())
                        .toList()
        );
        int idx = -1;
        for (int i = 0; i < sameRole.size(); i++) {
            sameRole.get(i).setSortOrder(i + 1);
            if (sameRole.get(i).getId().equals(id)) idx = i;
        }
        int swapIdx = "up".equalsIgnoreCase(direction) ? idx - 1 : idx + 1;
        if (idx >= 0 && swapIdx >= 0 && swapIdx < sameRole.size()) {
            java.util.Collections.swap(sameRole, idx, swapIdx);
            for (int i = 0; i < sameRole.size(); i++) {
                sameRole.get(i).setSortOrder(i + 1);
            }
            navMenuRepo.saveAll(sameRole);
        }
        return "redirect:/admin/menus";
    }

    @PostMapping("/menus/{id}/toggle")
    public String toggleMenu(@PathVariable Long id) {
        NavMenu m = navMenuRepo.findById(id).orElseThrow();
        m.setActive(!m.isActive());
        navMenuRepo.save(m);
        return "redirect:/admin/menus";
    }

    @PostMapping("/menus/{id}/delete")
    public String deleteMenu(@PathVariable Long id, RedirectAttributes ra) {
        navMenuRepo.deleteById(id);
        ra.addFlashAttribute("infoMessage", "Đã xóa mục menu.");
        return "redirect:/admin/menus";
    }

    @PostMapping("/menus/reset")
    public String resetMenus(RedirectAttributes ra) {
        DataInitializer.seedDefaultMenus(navMenuRepo);
        ra.addFlashAttribute("successMessage", "Đã khôi phục menu mặc định cho Học sinh & Giáo viên.");
        return "redirect:/admin/menus";
    }

    // ==================== 4. QUẢN LÝ PHẢN HỒI & CÀI ĐẶT HỆ THỐNG ====================

    @GetMapping("/contacts")
    @Transactional(readOnly = true)
    public String contacts(@RequestParam(defaultValue = "all") String status, Model model) {
        List<ContactFeedback> list = switch (status) {
            case "pending", "resolved" -> feedbackRepo.findByStatusOrderByCreatedAtDesc(status);
            default -> feedbackRepo.findAllByOrderByCreatedAtDesc();
        };
        model.addAttribute("contacts", list);
        model.addAttribute("status", status);
        model.addAttribute("pendingCount", feedbackRepo.countByStatus("pending"));
        return "admin/contacts";
    }

    @PostMapping("/contacts/{id}/resolve")
    @Transactional
    public String resolveContact(@PathVariable Long id,
                                 @RequestParam(required = false) String adminNotes,
                                 HttpSession session,
                                 RedirectAttributes ra) {
        ContactFeedback fb = feedbackRepo.findById(id).orElseThrow();
        fb.setStatus("resolved");
        fb.setAdminNotes(adminNotes);
        feedbackRepo.save(fb);

        // Báo lại cho người đã gửi phản hồi
        if (fb.getUser() != null) {
            Long adminId = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
            User admin = adminId != null ? userRepo.findById(adminId).orElse(null) : null;
            String note = (adminNotes != null && !adminNotes.isBlank()) ? ": " + adminNotes.trim() : ".";
            notificationRepo.save(AppNotification.builder()
                    .user(fb.getUser())
                    .sender(admin)
                    .type("SYSTEM")
                    .title("Phản hồi của bạn đã được xử lý")
                    .message("Phản hồi \"" + fb.getSubject() + "\" đã được Quản trị viên xử lý" + note)
                    .link("/contact")
                    .build());
        }

        ra.addFlashAttribute("successMessage", "Đã đánh dấu phản hồi là đã xử lý và thông báo cho người gửi.");
        return "redirect:/admin/contacts";
    }

    @PostMapping("/contacts/{id}/delete")
    public String deleteContact(@PathVariable Long id, RedirectAttributes ra) {
        feedbackRepo.deleteById(id);
        ra.addFlashAttribute("warningMessage", "Đã xóa phản hồi.");
        return "redirect:/admin/contacts";
    }

    @GetMapping("/settings")
    public String settings(Model model) {
        model.addAttribute("siteNameValue", settingRepo.findById("site_name").map(SiteSetting::getValue).orElse("LearnX"));
        model.addAttribute("siteTaglineValue", settingRepo.findById("site_tagline").map(SiteSetting::getValue).orElse("Hệ thống Học tập & Thi trực tuyến"));
        model.addAttribute("primaryColorValue", settingRepo.findById("primary_color").map(SiteSetting::getValue).orElse("#18181B"));
        model.addAttribute("logoUrlValue", settingRepo.findById("logo_url").map(SiteSetting::getValue).orElse(""));
        model.addAttribute("geminiKeyValue", settingRepo.findById("gemini_api_key").map(SiteSetting::getValue).orElse(""));
        return "admin/settings";
    }

    @PostMapping("/settings")
    public String updateSettings(@RequestParam String siteName,
                                 @RequestParam String siteTagline,
                                 @RequestParam(defaultValue = "#18181B") String primaryColor,
                                 @RequestParam(required = false) String logoUrl,
                                 @RequestParam(required = false) String geminiApiKey,
                                 RedirectAttributes ra) {
        settingRepo.save(new SiteSetting("site_name", siteName.trim()));
        settingRepo.save(new SiteSetting("site_tagline", siteTagline.trim()));
        settingRepo.save(new SiteSetting("primary_color", primaryColor.trim()));
        settingRepo.save(new SiteSetting("logo_url", logoUrl != null ? logoUrl.trim() : ""));
        settingRepo.save(new SiteSetting("gemini_api_key", geminiApiKey != null ? geminiApiKey.trim() : ""));
        ra.addFlashAttribute("successMessage", "Đã lưu cấu hình hệ thống.");
        return "redirect:/admin/settings";
    }
}
