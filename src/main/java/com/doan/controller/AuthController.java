package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.FileStorageService;
import com.doan.util.PasswordUtil;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.*;

@Controller
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository userRepo;
    private final ContactFeedbackRepository feedbackRepo;
    private final AppNotificationRepository notificationRepo;
    private final SchoolClassRepository classRepo;
    private final CourseRepository courseRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final FileStorageService fileStorageService;

    @GetMapping("/")
    public String root(HttpSession session) {
        Object idObj = session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        if (idObj instanceof Long id) {
            return userRepo.findById(id)
                    .map(u -> "redirect:" + AuthInterceptor.homeFor(u))
                    .orElse("redirect:/login");
        }
        return "redirect:/login";
    }

    // ==================== AUTH & ADMIN LOGIN ====================

    @GetMapping("/login")
    public String loginForm(HttpSession session) {
        if (session.getAttribute(AuthInterceptor.SESSION_USER_ID) != null) {
            return "redirect:/";
        }
        return "auth/login";
    }

    @PostMapping("/login")
    public String login(@RequestParam String email,
                        @RequestParam String password,
                        HttpSession session,
                        RedirectAttributes ra) {
        var userOpt = userRepo.findByEmail(email.trim().toLowerCase());
        if (userOpt.isEmpty() || !PasswordUtil.matches(password, userOpt.get().getPassword())) {
            ra.addFlashAttribute("errorMessage", "Email hoặc mật khẩu không chính xác.");
            return "redirect:/login";
        }
        User user = userOpt.get();
        session.setAttribute(AuthInterceptor.SESSION_USER_ID, user.getId());
        ra.addFlashAttribute("successMessage", "Chào mừng " + user.getFullName() + " quay trở lại!");
        return "redirect:" + AuthInterceptor.homeFor(user);
    }

    @GetMapping("/admin/login")
    public String adminLoginForm(HttpSession session) {
        if (session.getAttribute(AuthInterceptor.SESSION_USER_ID) instanceof Long id) {
            var u = userRepo.findById(id).orElse(null);
            if (u != null && u.getRole() == User.Role.ADMIN) {
                return "redirect:/admin/dashboard";
            }
        }
        return "auth/admin-login";
    }

    @PostMapping("/admin/login")
    public String adminLogin(@RequestParam String email,
                             @RequestParam String password,
                             HttpSession session,
                             RedirectAttributes ra) {
        var userOpt = userRepo.findByEmail(email.trim().toLowerCase());
        if (userOpt.isEmpty() || !PasswordUtil.matches(password, userOpt.get().getPassword())) {
            ra.addFlashAttribute("errorMessage", "Thông tin đăng nhập Quản trị viên không đúng.");
            return "redirect:/admin/login";
        }
        User user = userOpt.get();
        if (user.getRole() != User.Role.ADMIN) {
            ra.addFlashAttribute("errorMessage", "Tài khoản này không có quyền Quản trị viên.");
            return "redirect:/admin/login";
        }
        session.setAttribute(AuthInterceptor.SESSION_USER_ID, user.getId());
        ra.addFlashAttribute("successMessage", "Đăng nhập cổng Quản trị thành công.");
        return "redirect:/admin/dashboard";
    }

    @GetMapping("/register")
    public String registerForm(HttpSession session) {
        if (session.getAttribute(AuthInterceptor.SESSION_USER_ID) != null) {
            return "redirect:/";
        }
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(@RequestParam String fullName,
                           @RequestParam String email,
                           @RequestParam String password,
                           @RequestParam(defaultValue = "STUDENT") String role,
                           HttpSession session,
                           RedirectAttributes ra) {
        String cleanEmail = email.trim().toLowerCase();
        if (fullName.isBlank() || cleanEmail.isBlank() || password.length() < 6) {
            ra.addFlashAttribute("errorMessage", "Vui lòng điền đầy đủ thông tin (mật khẩu tối thiểu 6 ký tự).");
            return "redirect:/register";
        }
        if (userRepo.existsByEmail(cleanEmail)) {
            ra.addFlashAttribute("errorMessage", "Email này đã được đăng ký trước đó.");
            return "redirect:/register";
        }

        User.Role userRole = "TEACHER".equalsIgnoreCase(role) ? User.Role.TEACHER : User.Role.STUDENT;
        User user = userRepo.save(User.builder()
                .fullName(fullName.trim())
                .email(cleanEmail)
                .password(PasswordUtil.hash(password))
                .role(userRole)
                .build());

        session.setAttribute(AuthInterceptor.SESSION_USER_ID, user.getId());
        ra.addFlashAttribute("successMessage", "Đăng ký tài khoản thành công!");
        return "redirect:" + AuthInterceptor.homeFor(user);
    }

    @PostMapping("/logout")
    public String logout(HttpSession session, RedirectAttributes ra) {
        session.invalidate();
        ra.addFlashAttribute("infoMessage", "Bạn đã đăng xuất khỏi hệ thống.");
        return "redirect:/login";
    }

    @GetMapping("/logout")
    public String logoutGet(HttpSession session, RedirectAttributes ra) {
        session.invalidate();
        ra.addFlashAttribute("infoMessage", "Bạn đã đăng xuất khỏi hệ thống.");
        return "redirect:/login";
    }

    // ==================== PROFILE & AVATAR ====================

    @GetMapping("/profile")
    public String profilePage(HttpSession session, Model model) {
        User user = currentUser(session);
        model.addAttribute("user", user);
        return "profile";
    }

    @PostMapping("/profile")
    public String updateProfile(@RequestParam String fullName,
                                @RequestParam(required = false) String phone,
                                @RequestParam(required = false) String birthday,
                                @RequestParam(required = false) String address,
                                HttpSession session,
                                RedirectAttributes ra) {
        User user = currentUser(session);
        user.setFullName(fullName.trim());
        user.setPhone(phone);
        user.setAddress(address);
        if (birthday != null && !birthday.isBlank()) {
            user.setBirthday(LocalDate.parse(birthday));
        }
        userRepo.save(user);
        ra.addFlashAttribute("successMessage", "Đã cập nhật hồ sơ cá nhân.");
        return "redirect:/profile";
    }

    @PostMapping("/profile/avatar")
    public String updateAvatar(@RequestParam MultipartFile avatarFile,
                               HttpSession session,
                               RedirectAttributes ra) {
        User user = currentUser(session);
        String url = fileStorageService.store(avatarFile, "avatars");
        if (url == null) {
            ra.addFlashAttribute("errorMessage", "Vui lòng chọn tệp ảnh hợp lệ.");
            return "redirect:/profile";
        }
        user.setAvatar(url);
        userRepo.save(user);
        ra.addFlashAttribute("successMessage", "Đã cập nhật ảnh đại diện.");
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 HttpSession session,
                                 RedirectAttributes ra) {
        User user = currentUser(session);
        if (!PasswordUtil.matches(currentPassword, user.getPassword())) {
            ra.addFlashAttribute("errorMessage", "Mật khẩu hiện tại không đúng.");
            return "redirect:/profile";
        }
        if (newPassword.length() < 6) {
            ra.addFlashAttribute("errorMessage", "Mật khẩu mới phải có ít nhất 6 ký tự.");
            return "redirect:/profile";
        }
        user.setPassword(PasswordUtil.hash(newPassword));
        userRepo.save(user);
        ra.addFlashAttribute("successMessage", "Đổi mật khẩu thành công.");
        return "redirect:/profile";
    }

    // ==================== CONTACT ====================

    @GetMapping("/contact")
    @Transactional(readOnly = true)
    public String contactPage(HttpSession session, Model model) {
        model.addAttribute("myFeedbacks", feedbackRepo.findByUserOrderByCreatedAtDesc(currentUser(session)));
        return "contact";
    }

    @PostMapping("/contact")
    public String submitContact(@RequestParam String subject,
                                @RequestParam String message,
                                @RequestParam(required = false) String phone,
                                HttpSession session,
                                RedirectAttributes ra) {
        User user = currentUser(session);
        feedbackRepo.save(ContactFeedback.builder()
                .user(user)
                .name(user.getFullName())
                .email(user.getEmail())
                .phone(phone != null && !phone.isBlank() ? phone : user.getPhone())
                .subject(subject.trim())
                .message(message.trim())
                .status("pending")
                .build());
        ra.addFlashAttribute("successMessage", "Cảm ơn bạn! Phản hồi đã được gửi tới Quản trị viên.");
        return "redirect:/contact";
    }

    // ==================== NOTIFICATION CENTER ====================

    @GetMapping("/notifications")
    @Transactional(readOnly = true)
    public String notificationsPage(@RequestParam(defaultValue = "inbox") String tab,
                                    @RequestParam(defaultValue = "all") String filter,
                                    @RequestParam(defaultValue = "ALL") String type,
                                    HttpSession session,
                                    Model model) {
        User user = currentUser(session);
        boolean canSend = user.getRole() == User.Role.ADMIN || user.getRole() == User.Role.TEACHER;
        String activeTab = (canSend && "sent".equalsIgnoreCase(tab)) ? "sent" : "inbox";

        List<AppNotification> list = "sent".equals(activeTab)
                ? (user.getRole() == User.Role.ADMIN
                    ? notificationRepo.findBySenderIsNotNullOrderByCreatedAtDesc()
                    : notificationRepo.findBySenderOrderByCreatedAtDesc(user))
                : notificationRepo.findByUserOrderByCreatedAtDesc(user);

        if ("inbox".equals(activeTab) && "unread".equalsIgnoreCase(filter)) {
            list = list.stream().filter(n -> !n.isRead()).toList();
        }
        if (!"ALL".equalsIgnoreCase(type)) {
            list = list.stream().filter(n -> type.equalsIgnoreCase(n.getType())).toList();
        }
        model.addAttribute("filter", filter);
        model.addAttribute("typeFilter", type);
        model.addAttribute("unreadCount", notificationRepo.countByUserAndReadFalse(user));

        if (canSend) {
            List<SchoolClass> classes = user.getRole() == User.Role.ADMIN
                    ? classRepo.findAll()
                    : classRepo.findByTeacherOrderByCreatedAtDesc(user);
            List<Course> courses = user.getRole() == User.Role.ADMIN
                    ? courseRepo.findAllByOrderByCreatedAtDesc()
                    : courseRepo.findByTeacherOrderByCreatedAtDesc(user);
            List<User> recipients = userRepo.findAll().stream()
                    .filter(u -> !u.getId().equals(user.getId()))
                    .toList();
            model.addAttribute("targetClasses", classes);
            model.addAttribute("targetCourses", courses);
            model.addAttribute("targetUsers", recipients);
        }

        model.addAttribute("canSend", canSend);
        model.addAttribute("activeTab", activeTab);
        model.addAttribute("notificationList", list);
        return "notifications";
    }

    @PostMapping("/notifications/send")
    @Transactional
    public String sendNotification(@RequestParam String targetType,
                                   @RequestParam(required = false) String targetRole,
                                   @RequestParam(required = false) Long classId,
                                   @RequestParam(required = false) Long courseId,
                                   @RequestParam(required = false) Long recipientId,
                                   @RequestParam(defaultValue = "SYSTEM") String type,
                                   @RequestParam String title,
                                   @RequestParam String message,
                                   @RequestParam(required = false) String link,
                                   HttpSession session,
                                   RedirectAttributes ra) {
        User sender = currentUser(session);
        if (sender.getRole() != User.Role.ADMIN && sender.getRole() != User.Role.TEACHER) {
            return "redirect:/notifications";
        }

        Set<User> targets = new LinkedHashSet<>();
        Course linkedCourse = null;

        switch (targetType) {
            case "all" -> {
                if (sender.getRole() == User.Role.ADMIN) {
                    userRepo.findAll().stream().filter(u -> !u.getId().equals(sender.getId())).forEach(targets::add);
                }
            }
            case "role" -> {
                if (sender.getRole() == User.Role.ADMIN && targetRole != null) {
                    userRepo.findByRole(User.Role.valueOf(targetRole)).stream()
                            .filter(u -> !u.getId().equals(sender.getId()))
                            .forEach(targets::add);
                }
            }
            case "class" -> {
                if (classId != null) {
                    classRepo.findById(classId).ifPresent(cls -> targets.addAll(cls.getStudents()));
                }
            }
            case "course" -> {
                if (courseId != null) {
                    linkedCourse = courseRepo.findById(courseId).orElse(null);
                    if (linkedCourse != null) {
                        enrollmentRepo.findByCourseOrderByEnrolledAtDesc(linkedCourse)
                                .forEach(e -> targets.add(e.getStudent()));
                        if (linkedCourse.getSchoolClass() != null) {
                            targets.addAll(linkedCourse.getSchoolClass().getStudents());
                        }
                    }
                }
            }
            case "user" -> {
                if (recipientId != null) {
                    userRepo.findById(recipientId).ifPresent(targets::add);
                }
            }
        }

        if (targets.isEmpty()) {
            ra.addFlashAttribute("warningMessage", "Không tìm thấy người nhận phù hợp.");
            return "redirect:/notifications";
        }

        String finalLink = (link != null && !link.isBlank()) ? link.trim()
                : (linkedCourse != null ? "/student/courses/" + linkedCourse.getId() + "/learn" : "/notifications");

        List<AppNotification> batch = new ArrayList<>();
        for (User target : targets) {
            batch.add(AppNotification.builder()
                    .user(target)
                    .sender(sender)
                    .course(linkedCourse)
                    .type(type)
                    .title(title.trim())
                    .message(message.trim())
                    .link(finalLink)
                    .build());
        }
        notificationRepo.saveAll(batch);

        ra.addFlashAttribute("successMessage", "Đã gửi thông báo tới " + batch.size() + " người nhận.");
        return "redirect:/notifications?tab=sent";
    }

    @PostMapping("/notifications/read-all")
    @Transactional
    public String markAllRead(HttpSession session, RedirectAttributes ra) {
        User user = currentUser(session);
        List<AppNotification> unread = notificationRepo.findByUserOrderByCreatedAtDesc(user).stream()
                .filter(n -> !n.isRead()).toList();
        unread.forEach(n -> n.setRead(true));
        notificationRepo.saveAll(unread);
        ra.addFlashAttribute("successMessage", "Đã đánh dấu " + unread.size() + " thông báo là đã đọc.");
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/delete-read")
    @Transactional
    public String deleteReadNotifications(HttpSession session, RedirectAttributes ra) {
        long removed = notificationRepo.deleteByUserAndReadTrue(currentUser(session));
        ra.addFlashAttribute("infoMessage", "Đã xóa " + removed + " thông báo đã đọc.");
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/{id}/read")
    public String markSingleRead(@PathVariable Long id, HttpSession session) {
        User user = currentUser(session);
        notificationRepo.findById(id).ifPresent(n -> {
            if (n.getUser().getId().equals(user.getId())) {
                n.setRead(true);
                notificationRepo.save(n);
            }
        });
        return "redirect:/notifications";
    }

    @PostMapping("/notifications/{id}/delete")
    public String deleteNotification(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User user = currentUser(session);
        notificationRepo.findById(id).ifPresent(n -> {
            if (n.getUser().getId().equals(user.getId()) || user.getRole() == User.Role.ADMIN) {
                notificationRepo.delete(n);
            }
        });
        ra.addFlashAttribute("infoMessage", "Đã xóa thông báo.");
        return "redirect:/notifications";
    }

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }
}
