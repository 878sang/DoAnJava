package com.doan.controller;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.service.ExamTextImportService;
import com.doan.service.FileStorageService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

@Controller
@RequestMapping("/teacher")
@RequiredArgsConstructor
public class TeacherController {

    private final UserRepository userRepo;
    private final SchoolClassRepository classRepo;
    private final FolderRepository folderRepo;
    private final DocumentRepository docRepo;
    private final CourseRepository courseRepo;
    private final CourseChapterRepository chapterRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final LessonProgressRepository progressRepo;
    private final VideoInteractionRepository interactionRepo;
    private final VideoInteractionResponseRepository interactionResponseRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamRepository examRepo;
    private final QuestionRepository questionRepo;
    private final QuestionOptionRepository optionRepo;
    private final ExamAttemptRepository attemptRepo;
    private final HomeworkRepository homeworkRepo;
    private final HomeworkSubmissionRepository submissionRepo;
    private final FileStorageService fileStorageService;
    private final ExamTextImportService examTextImportService;

    private User currentUser(HttpSession session) {
        Long id = (Long) session.getAttribute(AuthInterceptor.SESSION_USER_ID);
        return userRepo.findById(id).orElseThrow();
    }

    private Course ownedCourse(Long courseId, HttpSession session) {
        Course course = courseRepo.findById(courseId).orElseThrow();
        User teacher = currentUser(session);
        if (teacher.getRole() != User.Role.ADMIN && !course.getTeacher().getId().equals(teacher.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý khóa học này.");
        }
        return course;
    }

    private CourseLesson ownedLesson(Long lessonId, Long courseId, HttpSession session) {
        Course course = ownedCourse(courseId, session);
        CourseLesson lesson = lessonRepo.findById(lessonId).orElseThrow();
        if (!lesson.getCourse().getId().equals(course.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Bài học không thuộc khóa học này.");
        }
        return lesson;
    }

    private boolean canManageClass(User user, SchoolClass cls) {
        return user.getRole() == User.Role.ADMIN
                || (cls.getTeacher() != null && cls.getTeacher().getId().equals(user.getId()));
    }

    private boolean canManageHomework(User user, Homework hw) {
        return user.getRole() == User.Role.ADMIN
                || (hw.getTeacher() != null && hw.getTeacher().getId().equals(user.getId()));
    }

    private String generateUniqueJoinCode() {
        String code;
        do {
            code = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        } while (classRepo.findByJoinCode(code).isPresent());
        return code;
    }

    private String validateClassFields(String className, String academicYear) {
        if (className == null || className.trim().isEmpty()) {
            return "Tên lớp học không được để trống.";
        }
        String cleanName = className.trim();
        if (cleanName.length() < 2 || cleanName.length() > 80) {
            return "Tên lớp học phải từ 2 đến 80 ký tự.";
        }
        if (academicYear != null && academicYear.trim().length() > 30) {
            return "Niên khóa không được vượt quá 30 ký tự.";
        }
        return null;
    }

    // ==================== 0. ALIAS REDIRECTS (TƯƠNG THÍCH MENU DB CŨ)
    // ====================

    @GetMapping("/homework")
    public String legacyHomework() {
        return "redirect:/teacher/homeworks";
    }

    @GetMapping("/students")
    public String legacyStudents() {
        return "redirect:/teacher/classes";
    }

    @GetMapping("/contact")
    public String legacyContact() {
        return "redirect:/contact";
    }

    // ==================== 1. TỔNG QUAN GIÁO VIÊN ====================

    @GetMapping("/dashboard")
    @Transactional(readOnly = true)
    public String dashboard(HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<SchoolClass> classes = classRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Course> courses = courseRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Exam> exams = examRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Homework> homeworks = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Document> docs = docRepo.findByTeacherOrderByCreatedAtDesc(teacher);

        model.addAttribute("classCount", classes.size());
        model.addAttribute("courseCount", courses.size());
        model.addAttribute("examCount", exams.size());
        model.addAttribute("homeworkCount", homeworks.size());
        model.addAttribute("docCount", docs.size());
        model.addAttribute("recentExams", exams.stream().limit(5).toList());
        model.addAttribute("recentHomeworks", homeworks.stream().limit(5).toList());
        return "teacher/dashboard";
    }

    // ==================== 2. QUẢN LÝ LỚP HỌC & CHI TIẾT LỚP ====================

    @GetMapping("/classes")
    @Transactional(readOnly = true)
    public String classes(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/classes";
    }

    @PostMapping("/classes")
    public String createClass(@RequestParam(required = false) String className,
            @RequestParam(required = false) String academicYear,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        String error = validateClassFields(className, academicYear);
        if (error != null) {
            ra.addFlashAttribute("errorMessage", error);
            return "redirect:/teacher/classes";
        }
        String cleanName = className.trim();
        String cleanYear = (academicYear != null && !academicYear.isBlank()) ? academicYear.trim() : "2026 - 2027";
        String code = generateUniqueJoinCode();
        classRepo.save(SchoolClass.builder()
                .teacher(teacher)
                .className(cleanName)
                .academicYear(cleanYear)
                .joinCode(code)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo lớp học \"" + cleanName + "\" (Mã tham gia: " + code + ").");
        return "redirect:/teacher/classes";
    }

    @GetMapping("/classes/{id}")
    @Transactional(readOnly = true)
    public String classDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xem hoặc quản lý lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        model.addAttribute("schoolClass", cls);
        model.addAttribute("classExams", examRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        model.addAttribute("classHomeworks", homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls));
        return "teacher/class-detail";
    }

    @PostMapping("/classes/{id}/update")
    public String updateClass(@PathVariable Long id,
            @RequestParam(required = false) String className,
            @RequestParam(required = false) String academicYear,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền chỉnh sửa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        String error = validateClassFields(className, academicYear);
        if (error != null) {
            ra.addFlashAttribute("errorMessage", error);
            return "redirect:/teacher/classes/" + id;
        }
        cls.setClassName(className.trim());
        cls.setAcademicYear(academicYear != null && !academicYear.isBlank() ? academicYear.trim() : null);
        classRepo.save(cls);
        ra.addFlashAttribute("successMessage", "Đã cập nhật thông tin lớp học \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/students/{studentId}/remove")
    @Transactional
    public String removeStudentFromClass(@PathVariable Long id, @PathVariable Long studentId,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền quản lý học sinh của lớp học này.");
            return "redirect:/teacher/classes";
        }
        boolean removed = cls.getStudents().removeIf(s -> s.getId().equals(studentId));
        if (!removed) {
            ra.addFlashAttribute("warningMessage", "Học sinh này không có trong danh sách lớp.");
            return "redirect:/teacher/classes/" + id;
        }
        classRepo.save(cls);
        ra.addFlashAttribute("warningMessage", "Đã gỡ học sinh khỏi lớp \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes/" + id;
    }

    @PostMapping("/classes/{id}/toggle-lock")
    public String toggleLock(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền khóa hoặc mở khóa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        cls.setLocked(!cls.isLocked());
        classRepo.save(cls);
        ra.addFlashAttribute("infoMessage", cls.isLocked()
                ? "Đã khóa lớp học \"" + cls.getClassName() + "\"."
                : "Đã mở khóa lớp học \"" + cls.getClassName() + "\".");
        return "redirect:/teacher/classes";
    }

    @PostMapping("/classes/{id}/delete")
    @Transactional
    public String deleteClass(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classRepo.findById(id).orElse(null);
        if (cls == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy lớp học.");
            return "redirect:/teacher/classes";
        }
        if (!canManageClass(teacher, cls)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa lớp học của giáo viên khác.");
            return "redirect:/teacher/classes";
        }
        String className = cls.getClassName();
        int studentCount = cls.getStudents().size();
        List<Homework> linkedHomeworks = homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Homework hw : linkedHomeworks) {
            hw.setSchoolClass(null);
        }
        homeworkRepo.saveAll(linkedHomeworks);

        List<Exam> linkedExams = examRepo.findBySchoolClassOrderByCreatedAtDesc(cls);
        for (Exam exam : linkedExams) {
            exam.setSchoolClass(null);
        }
        examRepo.saveAll(linkedExams);

        List<Course> linkedCourses = courseRepo.findBySchoolClass(cls);
        for (Course course : linkedCourses) {
            course.setSchoolClass(null);
        }
        courseRepo.saveAll(linkedCourses);

        List<Document> linkedDocs = docRepo.findBySchoolClass(cls);
        for (Document doc : linkedDocs) {
            doc.setSchoolClass(null);
        }
        docRepo.saveAll(linkedDocs);

        List<Folder> linkedFolders = folderRepo.findBySchoolClass(cls);
        for (Folder folder : linkedFolders) {
            folder.setSchoolClass(null);
        }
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
        return "redirect:/teacher/classes";
    }

    // ==================== 3. COURSE STUDIO & VIDEO TƯƠNG TÁC ====================

    @GetMapping("/courses")
    @Transactional(readOnly = true)
    public String courses(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Course> allCourses = courseRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            allCourses = allCourses.stream()
                    .filter(c -> c.getTitle().toLowerCase().contains(kw)
                            || (c.getSubjectName() != null && c.getSubjectName().toLowerCase().contains(kw)))
                    .toList();
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            allCourses = allCourses.stream()
                    .filter(c -> c.getStatus() != null && c.getStatus().name().equalsIgnoreCase(status))
                    .toList();
        }

        Map<Long, Long> enrollmentCountMap = new HashMap<>();
        Map<Long, Integer> interactionCountMap = new HashMap<>();
        for (Course c : allCourses) {
            enrollmentCountMap.put(c.getId(), enrollmentRepo.countByCourse(c));
            int qCount = 0;
            for (CourseLesson ls : lessonRepo.findByCourseOrderByPositionAsc(c)) {
                qCount += interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls).size();
            }
            interactionCountMap.put(c.getId(), qCount);
        }

        model.addAttribute("courses", allCourses);
        model.addAttribute("enrollmentCountMap", enrollmentCountMap);
        model.addAttribute("interactionCountMap", interactionCountMap);
        model.addAttribute("q", q);
        model.addAttribute("selectedStatus", status != null && !status.isBlank() ? status : "ALL");
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/courses";
    }

    @PostMapping("/courses")
    @Transactional
    public String createCourse(@RequestParam String title,
            @RequestParam(required = false) String subjectName,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "true") boolean isPublic,
            @RequestParam(defaultValue = "PUBLISHED") String status,
            @RequestParam(required = false) MultipartFile coverImageFile,
            @RequestParam(required = false) String coverImageUrl,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        String coverPath = null;
        if (coverImageFile != null && !coverImageFile.isEmpty()) {
            coverPath = fileStorageService.store(coverImageFile, "courses");
        } else if (coverImageUrl != null && !coverImageUrl.isBlank()) {
            coverPath = coverImageUrl.trim();
        }
        Course.Status courseStatus;
        try {
            courseStatus = Course.Status.valueOf(status);
        } catch (IllegalArgumentException ex) {
            courseStatus = Course.Status.PUBLISHED;
        }
        Course course = courseRepo.save(Course.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .subjectName(subjectName != null && !subjectName.isBlank() ? subjectName.trim() : "Chuyên đề")
                .description(description)
                .coverImage(coverPath)
                .isPublic(isPublic)
                .status(courseStatus)
                .build());
        chapterRepo
                .save(CourseChapter.builder().course(course).title("Chương 1: Nội dung trọng tâm").position(1).build());
        ra.addFlashAttribute("successMessage", "Đã tạo khóa học mới \"" + course.getTitle() + "\".");
        return "redirect:/teacher/courses/" + course.getId();
    }

    @GetMapping("/courses/{id}")
    @Transactional(readOnly = true)
    public String courseDetail(@PathVariable Long id,
            @RequestParam(required = false) Long lessonId,
            @RequestParam(required = false) String tab,
            @RequestParam(required = false) String subTab,
            HttpSession session, Model model) {
        User teacher = currentUser(session);
        Course course = ownedCourse(id, session);
        List<CourseLesson> allLessons = lessonRepo.findByCourseOrderByPositionAsc(course);

        CourseLesson activeLesson = null;
        if (lessonId != null) {
            activeLesson = allLessons.stream().filter(l -> l.getId().equals(lessonId)).findFirst().orElse(null);
        }
        if (activeLesson == null && !allLessons.isEmpty()) {
            activeLesson = allLessons.get(0);
        }

        Map<Long, List<VideoInteraction>> interactionsByLesson = new HashMap<>();
        Map<Long, Long> interactionAttemptsMap = new HashMap<>();
        Map<Long, Integer> interactionRateMap = new HashMap<>();
        Map<Long, List<Document>> docsByLesson = new HashMap<>();
        Map<Long, List<Exam>> examsByLesson = new HashMap<>();
        List<LessonDiscussion> allDiscussions = new ArrayList<>();

        int videosWithInteractionsCount = 0;
        long totalCourseInteractionResponses = 0;
        long totalCourseInteractionCorrect = 0;

        for (CourseLesson ls : allLessons) {
            List<VideoInteraction> list = interactionRepo.findByLessonOrderByTimestampSecondsAsc(ls);
            interactionsByLesson.put(ls.getId(), list);
            if (!list.isEmpty()) {
                videosWithInteractionsCount++;
            }
            for (VideoInteraction vi : list) {
                long totalResp = interactionResponseRepo.countByInteraction(vi);
                long correctResp = interactionResponseRepo.countByInteractionAndCorrectTrue(vi);
                interactionAttemptsMap.put(vi.getId(), totalResp);
                interactionRateMap.put(vi.getId(),
                        totalResp > 0 ? (int) Math.round((correctResp * 100.0) / totalResp) : 0);
                totalCourseInteractionResponses += totalResp;
                totalCourseInteractionCorrect += correctResp;
            }
            docsByLesson.put(ls.getId(), docRepo.findByLessonOrderByCreatedAtDesc(ls));
            examsByLesson.put(ls.getId(), examRepo.findByLessonOrderByCreatedAtDesc(ls));
            allDiscussions.addAll(discussionRepo.findByLessonAndParentIsNullOrderByPinnedDescCreatedAtDesc(ls));
        }

        allDiscussions.sort(Comparator
                .comparing(LessonDiscussion::isPinned).reversed()
                .thenComparing(LessonDiscussion::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));

        long unresolvedDiscussionsCount = allDiscussions.stream().filter(d -> !d.isResolved()).count();
        long resolvedDiscussionsCount = allDiscussions.stream().filter(LessonDiscussion::isResolved).count();
        long pinnedDiscussionsCount = allDiscussions.stream().filter(LessonDiscussion::isPinned).count();
        int courseInteractionAccuracyPercent = totalCourseInteractionResponses > 0
                ? (int) Math.round((totalCourseInteractionCorrect * 100.0) / totalCourseInteractionResponses)
                : 0;

        List<CourseEnrollment> enrollments = enrollmentRepo.findByCourseOrderByEnrolledAtDesc(course);
        Map<Long, Long> studentCompletedMap = new HashMap<>();
        Map<Long, Integer> studentPercentMap = new HashMap<>();
        Map<Long, Long> studentQuizCorrectMap = new HashMap<>();
        Map<Long, Long> studentQuizAnsweredMap = new HashMap<>();
        int totalCourseInteractions = interactionsByLesson.values().stream().mapToInt(List::size).sum();
        int sumProgressPercent = 0;
        int completedStudentsCount = 0;

        Map<Long, List<Map<String, Object>>> studentLessonDetailsMap = new HashMap<>();

        for (CourseEnrollment en : enrollments) {
            User stu = en.getStudent();
            Long sid = stu.getId();
            List<LessonProgress> stuProgresses = progressRepo.findByStudentAndCourse(stu, course);
            long doneCount = 0;
            int sumLessonPct = 0;
            long qAnswered = 0;
            long qCorrect = 0;
            List<Map<String, Object>> details = new ArrayList<>();

            for (CourseLesson ls : allLessons) {
                LessonProgress lp = stuProgresses.stream()
                        .filter(p -> p.getLesson().getId().equals(ls.getId()))
                        .findFirst().orElse(null);
                boolean isDone = lp != null && lp.isCompleted();
                int pos = lp != null ? lp.getLastPositionSeconds() : 0;
                int lsPct = isDone ? 100
                        : (ls.getDurationSeconds() > 0 ? Math.min(99, (int) Math.round((pos * 100.0) / ls.getDurationSeconds())) : 0);
                if (isDone) doneCount++;
                sumLessonPct += lsPct;

                var responses = interactionResponseRepo.findByStudentAndInteractionLesson(stu, ls);
                int lsQTotal = interactionsByLesson.getOrDefault(ls.getId(), List.of()).size();
                long lsQCorrect = responses.stream().filter(VideoInteractionResponse::isCorrect).count();
                qAnswered += responses.size();
                qCorrect += lsQCorrect;

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("title", ls.getTitle());
                item.put("completed", isDone);
                item.put("percent", lsPct);
                item.put("qTotal", lsQTotal);
                item.put("qAnswered", responses.size());
                item.put("qCorrect", lsQCorrect);
                details.add(item);
            }

            // Tiến độ khóa học = trung bình cộng % của tất cả các bài học
            int pct = allLessons.isEmpty() ? 0 : (int) Math.round(sumLessonPct * 1.0 / allLessons.size());
            studentCompletedMap.put(sid, doneCount);
            studentPercentMap.put(sid, pct);
            studentLessonDetailsMap.put(sid, details);
            sumProgressPercent += pct;
            if (!allLessons.isEmpty() && doneCount >= allLessons.size())
                completedStudentsCount++;

            studentQuizAnsweredMap.put(sid, qAnswered);
            studentQuizCorrectMap.put(sid, qCorrect);
        }
        int avgCourseProgress = enrollments.isEmpty() ? 0 : Math.round(sumProgressPercent * 1.0f / enrollments.size());
        model.addAttribute("studentLessonDetailsMap", studentLessonDetailsMap);

        model.addAttribute("course", course);
        model.addAttribute("activeTab", tab != null && !tab.isBlank() ? tab : "content");
        model.addAttribute("activeSubTab", subTab != null && !subTab.isBlank() ? subTab : "video");
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("allLessons", allLessons);
        model.addAttribute("activeLesson", activeLesson);
        model.addAttribute("interactionsByLesson", interactionsByLesson);
        model.addAttribute("interactionAttemptsMap", interactionAttemptsMap);
        model.addAttribute("interactionRateMap", interactionRateMap);
        model.addAttribute("videosWithInteractionsCount", videosWithInteractionsCount);
        model.addAttribute("totalCourseInteractionResponses", totalCourseInteractionResponses);
        model.addAttribute("courseInteractionAccuracyPercent", courseInteractionAccuracyPercent);
        model.addAttribute("docsByLesson", docsByLesson);
        model.addAttribute("examsByLesson", examsByLesson);
        model.addAttribute("discussions", allDiscussions);
        model.addAttribute("unresolvedDiscussionsCount", unresolvedDiscussionsCount);
        model.addAttribute("resolvedDiscussionsCount", resolvedDiscussionsCount);
        model.addAttribute("pinnedDiscussionsCount", pinnedDiscussionsCount);
        model.addAttribute("enrollments", enrollments);
        model.addAttribute("studentCompletedMap", studentCompletedMap);
        model.addAttribute("studentPercentMap", studentPercentMap);
        model.addAttribute("studentQuizCorrectMap", studentQuizCorrectMap);
        model.addAttribute("studentQuizAnsweredMap", studentQuizAnsweredMap);
        model.addAttribute("totalCourseInteractions", totalCourseInteractions);
        model.addAttribute("avgCourseProgress", avgCourseProgress);
        model.addAttribute("completedStudentsCount", completedStudentsCount);
        model.addAttribute("teacherExams", examRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("teacherDocs", docRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/course-detail";
    }

    @PostMapping("/courses/{id}/update")
    public String updateCourse(@PathVariable Long id,
            @RequestParam String title,
            @RequestParam(required = false) String subjectName,
            @RequestParam(required = false) String description,
            @RequestParam(defaultValue = "PUBLISHED") String status,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "true") boolean isPublic,
            @RequestParam(required = false) MultipartFile coverImageFile,
            @RequestParam(required = false) String coverImageUrl,
            @RequestParam(required = false) Boolean removeCover,
            HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(id, session);
        course.setTitle(title.trim());
        course.setSubjectName(subjectName != null && !subjectName.isBlank() ? subjectName.trim() : "Chuyên đề");
        course.setDescription(description);
        course.setStatus(Course.Status.valueOf(status));
        course.setPublic(isPublic);
        course.setSchoolClass(classId != null ? classRepo.findById(classId).orElse(null) : null);

        if (Boolean.TRUE.equals(removeCover)) {
            fileStorageService.delete(course.getCoverImage());
            course.setCoverImage(null);
        }
        if (coverImageFile != null && !coverImageFile.isEmpty()) {
            fileStorageService.delete(course.getCoverImage());
            course.setCoverImage(fileStorageService.store(coverImageFile, "courses"));
        } else if (coverImageUrl != null && !coverImageUrl.isBlank()) {
            course.setCoverImage(coverImageUrl.trim());
        }

        courseRepo.save(course);
        ra.addFlashAttribute("successMessage", "Đã cập nhật thông tin & ảnh bìa khóa học.");
        return "redirect:/teacher/courses/" + id + "?tab=info";
    }

    @PostMapping("/courses/{id}/chapters")
    public String addChapter(@PathVariable Long id, @RequestParam String title,
            HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(id, session);
        int nextPos = course.getChapters().size() + 1;
        chapterRepo.save(CourseChapter.builder().course(course).title(title.trim()).position(nextPos).build());
        ra.addFlashAttribute("successMessage", "Đã thêm chương \"" + title + "\".");
        return "redirect:/teacher/courses/" + id;
    }

    @PostMapping("/courses/{cid}/chapters/{chid}/update")
    public String updateChapter(@PathVariable Long cid, @PathVariable Long chid,
            @RequestParam String title,
            HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        CourseChapter chapter = chapterRepo.findById(chid).orElseThrow();
        if (!chapter.getCourse().getId().equals(cid)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Chương không thuộc khóa học này.");
        }
        if (title != null && !title.isBlank()) {
            chapter.setTitle(title.trim());
            chapterRepo.save(chapter);
            ra.addFlashAttribute("successMessage", "Đã đổi tên chương thành \"" + chapter.getTitle() + "\".");
        }
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{cid}/chapters/{chid}/move")
    @Transactional
    public String moveChapter(@PathVariable Long cid, @PathVariable Long chid,
            @RequestParam String direction,
            HttpSession session) {
        Course course = ownedCourse(cid, session);
        List<CourseChapter> chapters = new ArrayList<>(chapterRepo.findByCourseOrderByPositionAsc(course));
        int idx = -1;
        for (int i = 0; i < chapters.size(); i++) {
            chapters.get(i).setPosition(i + 1);
            if (chapters.get(i).getId().equals(chid))
                idx = i;
        }
        int swapIdx = "up".equalsIgnoreCase(direction) ? idx - 1 : idx + 1;
        if (idx >= 0 && swapIdx >= 0 && swapIdx < chapters.size()) {
            Collections.swap(chapters, idx, swapIdx);
            for (int i = 0; i < chapters.size(); i++) {
                chapters.get(i).setPosition(i + 1);
            }
            chapterRepo.saveAll(chapters);
            resequenceCourseLessons(course);
        }
        return "redirect:/teacher/courses/" + cid;
    }

    private void resequenceCourseLessons(Course course) {
        List<CourseChapter> chapters = chapterRepo.findByCourseOrderByPositionAsc(course);
        int globalPos = 1;
        List<CourseLesson> toUpdate = new ArrayList<>();
        for (CourseChapter ch : chapters) {
            List<CourseLesson> chLessons = lessonRepo.findByChapterOrderByPositionAsc(ch);
            for (CourseLesson ls : chLessons) {
                ls.setPosition(globalPos++);
                toUpdate.add(ls);
            }
        }
        if (!toUpdate.isEmpty()) {
            lessonRepo.saveAll(toUpdate);
        }
    }

    @PostMapping("/courses/{cid}/chapters/{chid}/delete")
    @Transactional
    public String deleteChapter(@PathVariable Long cid, @PathVariable Long chid,
            HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        CourseChapter chapter = chapterRepo.findById(chid).orElseThrow();
        if (!chapter.getCourse().getId().equals(cid))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Chương không thuộc khóa học này.");
        List<CourseLesson> chLessons = new ArrayList<>(lessonRepo.findByChapterOrderByPositionAsc(chapter));
        for (CourseLesson ls : chLessons) {
            cleanupLessonDependencies(ls);
        }
        chapterRepo.delete(chapter);
        ra.addFlashAttribute("warningMessage", "Đã xóa chương.");
        return "redirect:/teacher/courses/" + cid;
    }

    @PostMapping("/courses/{courseId}/chapters/{chapterId}/lessons")
    public String addLesson(@PathVariable Long courseId,
            @PathVariable Long chapterId,
            @RequestParam String title,
            @RequestParam(required = false) String content,
            @RequestParam(defaultValue = "YOUTUBE") String videoType,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(required = false) MultipartFile videoFile,
            @RequestParam(defaultValue = "600") int durationSeconds,
            @RequestParam(defaultValue = "false") boolean preventSkip,
            HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(courseId, session);
        CourseChapter chapter = chapterRepo.findById(chapterId).orElseThrow();
        if (!chapter.getCourse().getId().equals(courseId))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Chương không thuộc khóa học này.");
        int nextPos = chapter.getLessons().size() + 1;

        String finalUrl = videoUrl;
        CourseLesson.VideoType typeEnum = CourseLesson.VideoType.valueOf(videoType);
        if (videoFile != null && !videoFile.isEmpty()) {
            finalUrl = fileStorageService.store(videoFile, "videos");
            typeEnum = CourseLesson.VideoType.UPLOAD;
        }

        lessonRepo.save(CourseLesson.builder()
                .course(course)
                .chapter(chapter)
                .title(title.trim())
                .content(content)
                .videoType(typeEnum)
                .videoUrl(finalUrl)
                .durationSeconds(durationSeconds)
                .preventSkip(preventSkip)
                .position(nextPos)
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm bài giảng mới.");
        return "redirect:/teacher/courses/" + courseId;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/update")
    public String updateLesson(@PathVariable Long cid,
            @PathVariable Long lid,
            @RequestParam String title,
            @RequestParam(required = false) String content,
            @RequestParam(defaultValue = "YOUTUBE") String videoType,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(required = false) MultipartFile videoFile,
            @RequestParam(defaultValue = "600") int durationSeconds,
            @RequestParam(defaultValue = "false") boolean preventSkip,
            HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        if (title == null || title.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài giảng không được để trống.");
            return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid;
        }

        CourseLesson.VideoType typeEnum = CourseLesson.VideoType.valueOf(videoType);
        lesson.setTitle(title.trim());
        lesson.setContent(content != null ? content.trim() : "");
        lesson.setDurationSeconds(Math.max(0, durationSeconds));
        lesson.setPreventSkip(preventSkip);

        if (videoFile != null && !videoFile.isEmpty()) {
            String storedUrl = fileStorageService.store(videoFile, "videos");
            lesson.setVideoUrl(storedUrl);
            lesson.setVideoType(CourseLesson.VideoType.UPLOAD);
        } else if (typeEnum == CourseLesson.VideoType.YOUTUBE) {
            lesson.setVideoType(CourseLesson.VideoType.YOUTUBE);
            lesson.setVideoUrl(videoUrl != null ? videoUrl.trim() : "");
        } else if (typeEnum == CourseLesson.VideoType.NONE) {
            lesson.setVideoType(CourseLesson.VideoType.NONE);
            lesson.setVideoUrl(null);
        } else {
            lesson.setVideoType(CourseLesson.VideoType.UPLOAD);
            if (videoUrl != null && !videoUrl.isBlank()) {
                lesson.setVideoUrl(videoUrl.trim());
            }
        }

        lessonRepo.save(lesson);
        ra.addFlashAttribute("successMessage",
                "Đã cập nhật thông tin & video bài giảng \"" + lesson.getTitle() + "\".");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/move")
    @Transactional
    public String moveLesson(@PathVariable Long cid, @PathVariable Long lid,
            @RequestParam String direction,
            HttpSession session) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        CourseChapter chapter = lesson.getChapter();
        if (chapter != null) {
            List<CourseLesson> siblings = new ArrayList<>(lessonRepo.findByChapterOrderByPositionAsc(chapter));
            int idx = -1;
            for (int i = 0; i < siblings.size(); i++) {
                if (siblings.get(i).getId().equals(lid))
                    idx = i;
            }
            int swapIdx = "up".equalsIgnoreCase(direction) ? idx - 1 : idx + 1;
            if (idx >= 0 && swapIdx >= 0 && swapIdx < siblings.size()) {
                Collections.swap(siblings, idx, swapIdx);
                int base = 1;
                for (CourseChapter ch : chapterRepo.findByCourseOrderByPositionAsc(lesson.getCourse())) {
                    List<CourseLesson> list = ch.getId().equals(chapter.getId())
                            ? siblings
                            : lessonRepo.findByChapterOrderByPositionAsc(ch);
                    for (CourseLesson ls : list) {
                        ls.setPosition(base++);
                    }
                    lessonRepo.saveAll(list);
                }
            }
        }
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/delete")
    @Transactional
    public String deleteLesson(@PathVariable Long cid, @PathVariable Long lid,
            HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        cleanupLessonDependencies(lesson);
        lessonRepo.delete(lesson);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài giảng.");
        return "redirect:/teacher/courses/" + cid;
    }

    private void cleanupLessonDependencies(CourseLesson lesson) {
        // Xóa phản hồi & câu hỏi tương tác của bài
        List<VideoInteraction> interactions = interactionRepo.findByLessonOrderByTimestampSecondsAsc(lesson);
        for (VideoInteraction vi : interactions) {
            interactionResponseRepo.deleteByInteraction(vi);
        }
        interactionResponseRepo.flush();
        if (!interactions.isEmpty()) {
            interactionRepo.deleteAll(interactions);
            interactionRepo.flush();
        }
        // Xóa tiến độ học & thảo luận của bài
        progressRepo.deleteByLesson(lesson);
        discussionRepo.deleteByLesson(lesson);
        // Gỡ liên kết tài liệu & đề thi (giữ lại tài liệu/đề trong kho)
        for (Document doc : docRepo.findByLessonOrderByCreatedAtDesc(lesson)) {
            doc.setLesson(null);
            docRepo.save(doc);
        }
        for (Exam exam : examRepo.findByLessonOrderByCreatedAtDesc(lesson)) {
            exam.setLesson(null);
            examRepo.save(exam);
        }
        // Gỡ liên kết bài tập về nhà (giữ nguyên bài tập)
        for (Homework hw : homeworkRepo.findAll()) {
            if (hw.getLesson() != null && hw.getLesson().getId().equals(lesson.getId())) {
                hw.setLesson(null);
                homeworkRepo.save(hw);
            }
        }
    }

    private int parseTimestampInput(String raw, Integer fallbackSeconds) {
        if (raw != null && !raw.isBlank()) {
            String s = raw.trim();
            if (s.contains(":")) {
                String[] parts = s.split(":");
                try {
                    if (parts.length == 2) {
                        return Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim());
                    } else if (parts.length == 3) {
                        return Integer.parseInt(parts[0].trim()) * 3600
                                + Integer.parseInt(parts[1].trim()) * 60
                                + Integer.parseInt(parts[2].trim());
                    }
                } catch (NumberFormatException ignored) {
                }
            } else {
                try {
                    return Integer.parseInt(s);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return fallbackSeconds != null ? fallbackSeconds : 0;
    }

    @PostMapping("/courses/{courseId}/lessons/{lessonId}/interactions")
    public String addInteraction(@PathVariable Long courseId,
            @PathVariable Long lessonId,
            @RequestParam(required = false) Integer timestampSeconds,
            @RequestParam(required = false) String timestampInput,
            @RequestParam(defaultValue = "MULTIPLE_CHOICE") VideoInteraction.QuestionType questionType,
            @RequestParam String question,
            @RequestParam(required = false, defaultValue = "") String optionsText,
            @RequestParam String correctAnswer,
            @RequestParam(required = false) String explanation,
            @RequestParam(defaultValue = "true") boolean required,
            HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lessonId, courseId, session);
        int ts = parseTimestampInput(timestampInput, timestampSeconds);
        if (ts < 0) {
            ra.addFlashAttribute("errorMessage", "Mốc thời gian không hợp lệ.");
            return "redirect:/teacher/courses/" + courseId;
        }
        String normalizedOptions = questionType == VideoInteraction.QuestionType.TRUE_FALSE
                ? "Đúng|Sai"
                : (questionType == VideoInteraction.QuestionType.SHORT_ANSWER ? "" : optionsText.trim());
        interactionRepo.save(VideoInteraction.builder()
                .lesson(lesson)
                .timestampSeconds(ts)
                .questionType(questionType)
                .question(question.trim())
                .optionsText(normalizedOptions)
                .correctAnswer(correctAnswer.trim())
                .explanation(explanation != null ? explanation.trim() : "")
                .required(required)
                .build());
        ra.addFlashAttribute("successMessage",
                "Đã gắn câu hỏi tương tác tại mốc " + String.format("%02d:%02d", ts / 60, ts % 60) + ".");
        return "redirect:/teacher/courses/" + courseId + "?lessonId=" + lessonId;
    }

    @PostMapping("/courses/{courseId}/lessons/{lessonId}/interactions/batch")
    @ResponseBody
    @Transactional
    public org.springframework.http.ResponseEntity<?> addInteractionsBatch(
            @PathVariable Long courseId,
            @PathVariable Long lessonId,
            @RequestBody List<Map<String, Object>> items,
            HttpSession session) {
        CourseLesson lesson = ownedLesson(lessonId, courseId, session);
        if (items == null || items.isEmpty()) {
            return org.springframework.http.ResponseEntity.badRequest()
                    .body(Map.of("error", "Danh sách câu hỏi không được để trống."));
        }

        List<VideoInteraction> toSave = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> item = items.get(i);
            String qText = item.get("question") != null ? item.get("question").toString().trim() : "";
            String correct = item.get("correctAnswer") != null ? item.get("correctAnswer").toString().trim() : "";
            if (qText.isBlank() || correct.isBlank()) {
                return org.springframework.http.ResponseEntity.badRequest()
                        .body(Map.of("error", "Câu hỏi #" + (i + 1) + " bị thiếu nội dung hoặc đáp án đúng."));
            }
            String tsRaw = item.get("timestampInput") != null ? item.get("timestampInput").toString() : "00:30";
            int ts = Math.max(0, parseTimestampInput(tsRaw, 0));

            String typeStr = item.get("questionType") != null ? item.get("questionType").toString().trim()
                    : "MULTIPLE_CHOICE";
            VideoInteraction.QuestionType qType;
            try {
                qType = VideoInteraction.QuestionType.valueOf(typeStr);
            } catch (IllegalArgumentException ex) {
                qType = VideoInteraction.QuestionType.MULTIPLE_CHOICE;
            }

            String optsRaw = item.get("optionsText") != null ? item.get("optionsText").toString().trim() : "";
            String normalizedOpts = qType == VideoInteraction.QuestionType.TRUE_FALSE
                    ? "Đúng|Sai"
                    : (qType == VideoInteraction.QuestionType.SHORT_ANSWER ? "" : optsRaw);

            String explanation = item.get("explanation") != null ? item.get("explanation").toString().trim() : "";
            boolean required = item.get("required") == null || Boolean.parseBoolean(item.get("required").toString());

            toSave.add(VideoInteraction.builder()
                    .lesson(lesson)
                    .timestampSeconds(ts)
                    .questionType(qType)
                    .question(qText)
                    .optionsText(normalizedOpts)
                    .correctAnswer(correct)
                    .explanation(explanation)
                    .required(required)
                    .build());
        }

        interactionRepo.saveAll(toSave);
        return org.springframework.http.ResponseEntity.ok(Map.of(
                "ok", true,
                "count", toSave.size(),
                "message", "Đã thêm thành công " + toSave.size() + " câu hỏi tương tác!"));
    }

    @PostMapping("/courses/{cid}/interactions/{iid}/update")
    public String updateInteraction(@PathVariable Long cid,
            @PathVariable Long iid,
            @RequestParam(required = false) String timestampInput,
            @RequestParam(required = false) Integer timestampSeconds,
            @RequestParam(defaultValue = "MULTIPLE_CHOICE") VideoInteraction.QuestionType questionType,
            @RequestParam String question,
            @RequestParam(required = false, defaultValue = "") String optionsText,
            @RequestParam String correctAnswer,
            @RequestParam(required = false) String explanation,
            HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        VideoInteraction interaction = interactionRepo.findById(iid).orElseThrow();
        if (!interaction.getLesson().getCourse().getId().equals(cid)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc khóa học này.");
        }
        int ts = parseTimestampInput(timestampInput,
                timestampSeconds != null ? timestampSeconds : interaction.getTimestampSeconds());
        String normalizedOptions = questionType == VideoInteraction.QuestionType.TRUE_FALSE
                ? "Đúng|Sai"
                : (questionType == VideoInteraction.QuestionType.SHORT_ANSWER ? "" : optionsText.trim());
        interaction.setTimestampSeconds(Math.max(0, ts));
        interaction.setQuestionType(questionType);
        interaction.setQuestion(question.trim());
        interaction.setOptionsText(normalizedOptions);
        interaction.setCorrectAnswer(correctAnswer.trim());
        interaction.setExplanation(explanation != null ? explanation.trim() : "");
        interactionRepo.save(interaction);
        ra.addFlashAttribute("successMessage",
                "Đã cập nhật câu hỏi tương tác tại mốc " + interaction.getFormattedTimestamp() + ".");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + interaction.getLesson().getId();
    }

    @PostMapping("/courses/{cid}/interactions/{iid}/delete")
    @Transactional
    public String deleteInteraction(@PathVariable Long cid, @PathVariable Long iid,
            HttpSession session, RedirectAttributes ra) {
        ownedCourse(cid, session);
        VideoInteraction interaction = interactionRepo.findById(iid).orElseThrow();
        if (!interaction.getLesson().getCourse().getId().equals(cid))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc khóa học này.");
        Long lessonId = interaction.getLesson().getId();
        interactionResponseRepo.deleteByInteraction(interaction);
        interactionRepo.delete(interaction);
        ra.addFlashAttribute("infoMessage", "Đã xóa câu hỏi tương tác.");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lessonId;
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-exam")
    public String attachExamToLesson(@PathVariable Long cid, @PathVariable Long lid,
            @RequestParam Long examId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Exam exam = examRepo.findById(examId).orElseThrow();
        User teacher = currentUser(session);
        if (teacher.getRole() != User.Role.ADMIN && !exam.getTeacher().getId().equals(teacher.getId()))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền gắn đề thi này.");
        exam.setCourse(lesson.getCourse());
        exam.setLesson(lesson);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã gắn đề \"" + exam.getTitle() + "\" vào bài giảng.");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=practice";
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/create-practice")
    @Transactional
    public String createPracticeForLesson(@PathVariable Long cid,
            @PathVariable Long lid,
            @RequestParam String title,
            @RequestParam(defaultValue = "15") int duration,
            @RequestParam(defaultValue = "5") int maxAttempts,
            HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        User teacher = currentUser(session);
        Exam exam = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(lesson.getCourse().getSchoolClass())
                .course(lesson.getCourse())
                .lesson(lesson)
                .title(title.trim())
                .type(Exam.ExamType.PRACTICE)
                .duration(Math.max(1, duration))
                .maxAttempts(Math.max(1, maxAttempts))
                .strict(false)
                .showResults(true)
                .status(Exam.Status.PUBLISHED)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo đề ôn luyện \"" + exam.getTitle()
                + "\" và gắn vào bài giảng. Bạn có thể thêm câu hỏi ngay bên dưới.");
        return "redirect:/teacher/exams/" + exam.getId();
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/detach-exam/{examId}")
    @Transactional
    public String detachExamFromLesson(@PathVariable Long cid, @PathVariable Long lid,
            @PathVariable Long examId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Exam exam = examRepo.findById(examId).orElseThrow();
        if (exam.getLesson() != null && exam.getLesson().getId().equals(lesson.getId())) {
            exam.setLesson(null);
            exam.setCourse(null);
            examRepo.save(exam);
            ra.addFlashAttribute("infoMessage", "Đã gỡ đề ôn luyện khỏi bài giảng.");
        }
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=practice";
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/upload-doc")
    @Transactional
    public String uploadDocToLesson(@PathVariable Long cid,
            @PathVariable Long lid,
            @RequestParam(required = false) String title,
            @RequestParam("file") MultipartFile file,
            HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        User teacher = currentUser(session);
        if (file == null || file.isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Vui lòng chọn tệp tài liệu để tải lên.");
            return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=docs";
        }
        String fileUrl = fileStorageService.store(file, "documents");
        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "Tai_lieu";
        String finalTitle = (title != null && !title.isBlank()) ? title.trim() : originalName;
        docRepo.save(Document.builder()
                .teacher(teacher)
                .schoolClass(lesson.getCourse().getSchoolClass())
                .course(lesson.getCourse())
                .lesson(lesson)
                .title(finalTitle)
                .fileUrl(fileUrl)
                .fileType(fileStorageService.detectFileType(originalName))
                .fileSize(file.getSize())
                .isPublic(lesson.getCourse().isPublic())
                .build());
        ra.addFlashAttribute("successMessage", "Đã tải lên & đính kèm tài liệu \"" + finalTitle + "\" vào bài giảng.");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=docs";
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/attach-doc")
    public String attachDocToLesson(@PathVariable Long cid, @PathVariable Long lid,
            @RequestParam Long docId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Document doc = docRepo.findById(docId).orElseThrow();
        User teacher = currentUser(session);
        if (teacher.getRole() != User.Role.ADMIN && !doc.getTeacher().getId().equals(teacher.getId()))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền gắn tài liệu này.");
        doc.setCourse(lesson.getCourse());
        doc.setLesson(lesson);
        docRepo.save(doc);
        ra.addFlashAttribute("successMessage", "Đã đính kèm tài liệu \"" + doc.getTitle() + "\".");
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=docs";
    }

    @PostMapping("/courses/{cid}/lessons/{lid}/detach-doc/{docId}")
    @Transactional
    public String detachDocFromLesson(@PathVariable Long cid, @PathVariable Long lid,
            @PathVariable Long docId, HttpSession session, RedirectAttributes ra) {
        CourseLesson lesson = ownedLesson(lid, cid, session);
        Document doc = docRepo.findById(docId).orElseThrow();
        if (doc.getLesson() != null && doc.getLesson().getId().equals(lesson.getId())) {
            doc.setLesson(null);
            doc.setCourse(null);
            docRepo.save(doc);
            ra.addFlashAttribute("infoMessage", "Đã gỡ tài liệu khỏi bài giảng.");
        }
        return "redirect:/teacher/courses/" + cid + "?lessonId=" + lid + "&subTab=docs";
    }

    @PostMapping("/courses/{cid}/discussions/{did}/pin")
    public String togglePinDiscussion(@PathVariable Long cid, @PathVariable Long did, HttpSession session) {
        ownedCourse(cid, session);
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        if (!d.getCourse().getId().equals(cid))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        d.setPinned(!d.isPinned());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid + "?tab=discussions";
    }

    @PostMapping("/courses/{cid}/discussions/{did}/resolve")
    public String toggleResolveDiscussion(@PathVariable Long cid, @PathVariable Long did, HttpSession session) {
        ownedCourse(cid, session);
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        if (!d.getCourse().getId().equals(cid))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        d.setResolved(!d.isResolved());
        discussionRepo.save(d);
        return "redirect:/teacher/courses/" + cid + "?tab=discussions";
    }

    @PostMapping("/courses/{cid}/discussions/{did}/reply")
    @Transactional
    public String replyDiscussion(@PathVariable Long cid,
            @PathVariable Long did,
            @RequestParam String content,
            @RequestParam(defaultValue = "true") boolean autoResolve,
            HttpSession session,
            RedirectAttributes ra) {
        ownedCourse(cid, session);
        User teacher = currentUser(session);
        LessonDiscussion parent = discussionRepo.findById(did).orElseThrow();
        if (!parent.getCourse().getId().equals(cid)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        }
        if (content != null && !content.isBlank()) {
            discussionRepo.save(LessonDiscussion.builder()
                    .course(parent.getCourse())
                    .lesson(parent.getLesson())
                    .user(teacher)
                    .parent(parent)
                    .content(content.trim())
                    .build());
            if (autoResolve && !parent.isResolved()) {
                parent.setResolved(true);
                discussionRepo.save(parent);
            }
            ra.addFlashAttribute("successMessage", "Đã gửi phản hồi giải đáp cho học viên.");
        }
        return "redirect:/teacher/courses/" + cid + "?tab=discussions";
    }

    @PostMapping("/courses/{cid}/discussions/{did}/delete")
    @Transactional
    public String deleteDiscussion(@PathVariable Long cid,
            @PathVariable Long did,
            HttpSession session,
            RedirectAttributes ra) {
        ownedCourse(cid, session);
        LessonDiscussion d = discussionRepo.findById(did).orElseThrow();
        if (!d.getCourse().getId().equals(cid)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Thảo luận không thuộc khóa học này.");
        }
        discussionRepo.delete(d);
        ra.addFlashAttribute("warningMessage", "Đã xóa câu hỏi thảo luận.");
        return "redirect:/teacher/courses/" + cid + "?tab=discussions";
    }

    @PostMapping("/courses/{id}/delete")
    @Transactional
    public String deleteCourse(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        Course course = ownedCourse(id, session);
        List<CourseLesson> allLessons = new ArrayList<>(lessonRepo.findByCourseOrderByPositionAsc(course));
        for (CourseLesson ls : allLessons) {
            cleanupLessonDependencies(ls);
        }
        progressRepo.deleteByCourse(course);
        discussionRepo.deleteByCourse(course);
        enrollmentRepo.deleteByCourse(course);
        // Gỡ liên kết course ở documents & exams nếu còn sót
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
        return "redirect:/teacher/courses";
    }

    // ==================== 4. QUẢN LÝ ĐỀ THI, IMPORT TEXT & NHÂN BẢN
    // ====================

    @GetMapping("/exams")
    @Transactional(readOnly = true)
    public String exams(HttpSession session, Model model) {
        User teacher = currentUser(session);
        model.addAttribute("exams", examRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/exams";
    }

    @PostMapping("/exams")
    public String createExam(@RequestParam String title,
            @RequestParam(defaultValue = "EXAM") String type,
            @RequestParam(defaultValue = "30") int duration,
            @RequestParam(defaultValue = "1") int maxAttempts,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "false") boolean strict,
            @RequestParam(defaultValue = "true") boolean showResults,
            @RequestParam(defaultValue = "false") boolean shuffleQuestions,
            @RequestParam(defaultValue = "false") boolean shuffleAnswers,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        Exam exam = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title(title.trim())
                .type(Exam.ExamType.valueOf(type))
                .duration(duration)
                .maxAttempts(maxAttempts)
                .strict(strict)
                .showResults(showResults)
                .shuffleQuestions(shuffleQuestions)
                .shuffleAnswers(shuffleAnswers)
                .status(Exam.Status.PUBLISHED)
                .build());
        ra.addFlashAttribute("successMessage", "Đã tạo đề mới. Bạn có thể thêm từng câu hoặc dán nhanh từ Word.");
        return "redirect:/teacher/exams/" + exam.getId();
    }

    @PostMapping("/exams/{id}/duplicate")
    @Transactional
    public String duplicateExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Exam src = examRepo.findById(id).orElseThrow();
        Exam copy = examRepo.save(Exam.builder()
                .teacher(teacher)
                .schoolClass(src.getSchoolClass())
                .course(src.getCourse())
                .title(src.getTitle() + " (Bản sao)")
                .type(src.getType())
                .duration(src.getDuration())
                .maxAttempts(src.getMaxAttempts())
                .strict(src.isStrict())
                .showResults(src.isShowResults())
                .shuffleQuestions(src.isShuffleQuestions())
                .shuffleAnswers(src.isShuffleAnswers())
                .status(Exam.Status.DRAFT)
                .build());

        for (Question q : src.getQuestions()) {
            Question newQ = questionRepo.save(Question.builder()
                    .exam(copy)
                    .content(q.getContent())
                    .explanation(q.getExplanation())
                    .score(q.getScore())
                    .questionType(q.getQuestionType())
                    .build());
            for (QuestionOption opt : q.getOptions()) {
                optionRepo.save(QuestionOption.builder()
                        .question(newQ)
                        .content(opt.getContent())
                        .correct(opt.isCorrect())
                        .build());
            }
        }
        ra.addFlashAttribute("successMessage", "Đã nhân bản đề thi thành công.");
        return "redirect:/teacher/exams/" + copy.getId();
    }

    @GetMapping("/exams/new")
    @Transactional(readOnly = true)
    public String newExamEditor(@RequestParam(defaultValue = "EXAM") String type,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Long lessonId,
            HttpSession session, Model model) {
        User teacher = currentUser(session);
        Exam.ExamType examType = "PRACTICE".equalsIgnoreCase(type) ? Exam.ExamType.PRACTICE : Exam.ExamType.EXAM;
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;
        Exam draft = Exam.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .title("")
                .type(examType)
                .duration(examType == Exam.ExamType.PRACTICE ? 30 : 45)
                .maxAttempts(examType == Exam.ExamType.PRACTICE ? 10 : 1)
                .strict(examType == Exam.ExamType.EXAM)
                .showResults(true)
                .shuffleQuestions(false)
                .shuffleAnswers(false)
                .status(Exam.Status.PUBLISHED)
                .build();
        model.addAttribute("isNew", true);
        model.addAttribute("exam", draft);
        model.addAttribute("courseIdParam", courseId);
        model.addAttribute("lessonIdParam", lessonId);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("attempts", List.of());
        model.addAttribute("editorQuestions", List.of());
        return "teacher/exam-detail";
    }

    @GetMapping("/exams/{id}")
    @Transactional(readOnly = true)
    public String examDetail(@PathVariable Long id, HttpSession session, Model model) {
        User teacher = currentUser(session);
        Exam exam = examRepo.findById(id).orElseThrow();
        List<ExamAttempt> attempts = attemptRepo.findByExamOrderByStartTimeDesc(exam);

        List<Map<String, Object>> editorQuestions = new ArrayList<>();
        for (Question q : exam.getQuestions()) {
            Map<String, Object> qMap = new LinkedHashMap<>();
            qMap.put("id", q.getId());
            qMap.put("content", q.getContent() != null ? q.getContent() : "");
            qMap.put("questionType", q.getQuestionType() != null ? q.getQuestionType().name() : "SINGLE_CHOICE");
            qMap.put("score", q.getScore());
            qMap.put("explanation", q.getExplanation() != null ? q.getExplanation() : "");
            List<Map<String, Object>> opts = new ArrayList<>();
            for (QuestionOption o : q.getOptions()) {
                Map<String, Object> oMap = new LinkedHashMap<>();
                oMap.put("id", o.getId());
                oMap.put("content", o.getContent() != null ? o.getContent() : "");
                oMap.put("correct", o.isCorrect());
                opts.add(oMap);
            }
            qMap.put("options", opts);
            editorQuestions.add(qMap);
        }

        model.addAttribute("isNew", false);
        model.addAttribute("exam", exam);
        model.addAttribute("courseIdParam", exam.getCourse() != null ? exam.getCourse().getId() : null);
        model.addAttribute("lessonIdParam", exam.getLesson() != null ? exam.getLesson().getId() : null);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("attempts", attempts);
        model.addAttribute("editorQuestions", editorQuestions);
        return "teacher/exam-detail";
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/exams/save")
    @ResponseBody
    @Transactional
    public org.springframework.http.ResponseEntity<?> saveExamFull(@RequestBody Map<String, Object> body,
            HttpSession session) {
        User teacher = currentUser(session);
        String title = body.get("title") != null ? body.get("title").toString().trim() : "";
        if (title.isBlank()) {
            return org.springframework.http.ResponseEntity.badRequest()
                    .body(Map.of("error", "Vui lòng nhập tên đề thi / đề ôn luyện."));
        }

        Long examId = body.get("id") != null && !body.get("id").toString().isBlank()
                ? Long.valueOf(body.get("id").toString())
                : null;
        boolean isUpdate = examId != null;

        Exam exam = isUpdate ? examRepo.findById(examId).orElseThrow() : Exam.builder().teacher(teacher).build();
        if (isUpdate && teacher.getRole() != User.Role.ADMIN && !exam.getTeacher().getId().equals(teacher.getId())) {
            return org.springframework.http.ResponseEntity.status(403)
                    .body(Map.of("error", "Bạn không có quyền chỉnh sửa đề thi này."));
        }

        String typeStr = body.get("type") != null ? body.get("type").toString() : "EXAM";
        Exam.ExamType examType = "PRACTICE".equalsIgnoreCase(typeStr) ? Exam.ExamType.PRACTICE : Exam.ExamType.EXAM;
        int duration = body.get("duration") != null ? Math.max(1, Integer.parseInt(body.get("duration").toString()))
                : 30;
        int maxAttempts = body.get("maxAttempts") != null
                ? Math.max(1, Integer.parseInt(body.get("maxAttempts").toString()))
                : (examType == Exam.ExamType.PRACTICE ? 10 : 1);
        String statusStr = body.get("status") != null ? body.get("status").toString() : "PUBLISHED";
        Exam.Status statusEnum;
        try {
            statusEnum = Exam.Status.valueOf(statusStr);
        } catch (IllegalArgumentException ex) {
            statusEnum = Exam.Status.PUBLISHED;
        }

        Long classId = body.get("classId") != null && !body.get("classId").toString().isBlank()
                ? Long.valueOf(body.get("classId").toString())
                : null;
        Long courseId = body.get("courseId") != null && !body.get("courseId").toString().isBlank()
                ? Long.valueOf(body.get("courseId").toString())
                : null;
        Long lessonId = body.get("lessonId") != null && !body.get("lessonId").toString().isBlank()
                ? Long.valueOf(body.get("lessonId").toString())
                : null;

        exam.setTitle(title);
        exam.setType(examType);
        exam.setDuration(duration);
        exam.setMaxAttempts(maxAttempts);
        exam.setStatus(statusEnum);
        exam.setStrict(examType == Exam.ExamType.EXAM && Boolean.TRUE.equals(body.get("strict")));
        exam.setShowResults(body.get("showResults") == null || Boolean.TRUE.equals(body.get("showResults")));
        exam.setShuffleQuestions(Boolean.TRUE.equals(body.get("shuffleQuestions")));
        exam.setShuffleAnswers(Boolean.TRUE.equals(body.get("shuffleAnswers")));
        exam.setSchoolClass(classId != null ? classRepo.findById(classId).orElse(null) : null);
        if (!isUpdate && courseId != null) {
            courseRepo.findById(courseId).ifPresent(exam::setCourse);
        }
        if (!isUpdate && lessonId != null) {
            lessonRepo.findById(lessonId).ifPresent(exam::setLesson);
        }

        exam = examRepo.save(exam);

        // Sync danh sách câu hỏi (giữ nguyên ID các câu đã tồn tại để bảo toàn lịch sử
        // làm bài)
        List<Map<String, Object>> qItems = (List<Map<String, Object>>) body.get("questions");
        if (qItems != null) {
            Map<Long, Question> existingById = new HashMap<>();
            if (isUpdate) {
                for (Question eq : exam.getQuestions()) {
                    existingById.put(eq.getId(), eq);
                }
            }
            Set<Long> keptIds = new HashSet<>();

            for (Map<String, Object> qm : qItems) {
                String qContent = qm.get("content") != null ? qm.get("content").toString().trim() : "";
                if (qContent.isBlank())
                    continue;

                Long qId = null;
                if (qm.get("id") != null && !qm.get("id").toString().isBlank()) {
                    try {
                        long parsedId = Long.parseLong(qm.get("id").toString());
                        if (existingById.containsKey(parsedId))
                            qId = parsedId;
                    } catch (NumberFormatException ignored) {
                    }
                }

                Question.QuestionType qType;
                try {
                    qType = Question.QuestionType.valueOf(
                            qm.get("questionType") != null ? qm.get("questionType").toString() : "SINGLE_CHOICE");
                } catch (IllegalArgumentException ex) {
                    qType = Question.QuestionType.SINGLE_CHOICE;
                }
                double qScore = qm.get("score") != null ? Double.parseDouble(qm.get("score").toString()) : 1.0;
                String qExp = qm.get("explanation") != null ? qm.get("explanation").toString().trim() : "";

                Question qEntity;
                if (qId != null) {
                    qEntity = existingById.get(qId);
                    qEntity.setContent(qContent);
                    qEntity.setQuestionType(qType);
                    qEntity.setScore(qScore);
                    qEntity.setExplanation(qExp);
                    keptIds.add(qId);
                } else {
                    qEntity = Question.builder()
                            .exam(exam)
                            .content(qContent)
                            .questionType(qType)
                            .score(qScore)
                            .explanation(qExp)
                            .build();
                }
                qEntity = questionRepo.save(qEntity);

                // Cập nhật phương án lựa chọn
                List<Map<String, Object>> optItems = (List<Map<String, Object>>) qm.get("options");
                if (qType == Question.QuestionType.TEXT) {
                    qEntity.getOptions().clear();
                } else if (optItems != null) {
                    Map<Long, QuestionOption> existingOpts = new HashMap<>();
                    for (QuestionOption eo : qEntity.getOptions()) {
                        if (eo.getId() != null)
                            existingOpts.put(eo.getId(), eo);
                    }
                    Set<Long> keptOptIds = new HashSet<>();
                    for (Map<String, Object> om : optItems) {
                        String optContent = om.get("content") != null ? om.get("content").toString().trim() : "";
                        if (optContent.isBlank())
                            continue;
                        boolean isCorrect = Boolean.TRUE.equals(om.get("correct"));
                        Long oId = null;
                        if (om.get("id") != null && !om.get("id").toString().isBlank()) {
                            try {
                                long parsedOId = Long.parseLong(om.get("id").toString());
                                if (existingOpts.containsKey(parsedOId))
                                    oId = parsedOId;
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        if (oId != null) {
                            QuestionOption existingOpt = existingOpts.get(oId);
                            existingOpt.setContent(optContent);
                            existingOpt.setCorrect(isCorrect);
                            optionRepo.save(existingOpt);
                            keptOptIds.add(oId);
                        } else {
                            QuestionOption newOpt = optionRepo.save(QuestionOption.builder()
                                    .question(qEntity)
                                    .content(optContent)
                                    .correct(isCorrect)
                                    .build());
                            qEntity.getOptions().add(newOpt);
                        }
                    }
                    if (!existingOpts.isEmpty()) {
                        qEntity.getOptions().removeIf(o -> o.getId() != null && !keptOptIds.contains(o.getId()));
                    }
                }
            }

            if (isUpdate) {
                for (Long oldId : existingById.keySet()) {
                    if (!keptIds.contains(oldId)) {
                        questionRepo.deleteById(oldId);
                    }
                }
            }
        }

        return org.springframework.http.ResponseEntity.ok(Map.of(
                "ok", true,
                "id", exam.getId(),
                "redirectUrl", "/teacher/exams/" + exam.getId(),
                "message", isUpdate ? "Đã cập nhật bộ đề thành công!" : "Đã tạo bộ đề mới thành công!"));
    }

    @PostMapping("/exams/{id}/update")
    public String updateExam(@PathVariable Long id,
            @RequestParam String title,
            @RequestParam int duration,
            @RequestParam int maxAttempts,
            @RequestParam String status,
            @RequestParam(defaultValue = "false") boolean strict,
            @RequestParam(defaultValue = "false") boolean showResults,
            @RequestParam(defaultValue = "false") boolean shuffleQuestions,
            @RequestParam(defaultValue = "false") boolean shuffleAnswers,
            RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        exam.setTitle(title.trim());
        exam.setDuration(duration);
        exam.setMaxAttempts(maxAttempts);
        exam.setStatus(Exam.Status.valueOf(status));
        exam.setStrict(strict);
        exam.setShowResults(showResults);
        exam.setShuffleQuestions(shuffleQuestions);
        exam.setShuffleAnswers(shuffleAnswers);
        examRepo.save(exam);
        ra.addFlashAttribute("successMessage", "Đã lưu cấu hình đề thi.");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{id}/import-text")
    @Transactional
    public String importQuestionsFromText(@PathVariable Long id,
            @RequestParam String rawText,
            @RequestParam(defaultValue = "1.0") double scorePerQuestion,
            RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        List<Question> parsed = examTextImportService.parseQuestions(rawText, exam, scorePerQuestion);
        if (parsed.isEmpty()) {
            ra.addFlashAttribute("errorMessage",
                    "Không nhận diện được câu hỏi nào. Hãy kiểm tra lại định dạng văn bản.");
            return "redirect:/teacher/exams/" + id;
        }
        questionRepo.saveAll(parsed);
        ra.addFlashAttribute("successMessage", "Đã nhập tự động " + parsed.size() + " câu hỏi từ văn bản!");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{id}/questions")
    @Transactional
    public String addQuestion(@PathVariable Long id,
            @RequestParam String content,
            @RequestParam(defaultValue = "SINGLE_CHOICE") String questionType,
            @RequestParam(defaultValue = "1.0") double score,
            @RequestParam(required = false) String explanation,
            @RequestParam(required = false) List<String> optionContents,
            @RequestParam(required = false) List<Integer> correctIndices,
            RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElseThrow();
        Question q = questionRepo.save(Question.builder()
                .exam(exam)
                .content(content.trim())
                .questionType(Question.QuestionType.valueOf(questionType))
                .score(score)
                .explanation(explanation)
                .build());

        if (optionContents != null) {
            for (int i = 0; i < optionContents.size(); i++) {
                String optText = optionContents.get(i);
                if (optText != null && !optText.isBlank()) {
                    boolean isCorr = correctIndices != null && correctIndices.contains(i);
                    optionRepo.save(QuestionOption.builder()
                            .question(q)
                            .content(optText.trim())
                            .correct(isCorr)
                            .build());
                }
            }
        }
        ra.addFlashAttribute("successMessage", "Đã thêm câu hỏi vào đề thi.");
        return "redirect:/teacher/exams/" + id;
    }

    @PostMapping("/exams/{examId}/questions/{qId}/delete")
    public String deleteQuestion(@PathVariable Long examId, @PathVariable Long qId, RedirectAttributes ra) {
        questionRepo.deleteById(qId);
        ra.addFlashAttribute("warningMessage", "Đã xóa câu hỏi.");
        return "redirect:/teacher/exams/" + examId;
    }

    @PostMapping("/exams/{id}/delete")
    @Transactional
    public String deleteExam(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        Exam exam = examRepo.findById(id).orElse(null);
        if (exam == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy đề thi.");
            return "redirect:/teacher/exams";
        }
        User teacher = currentUser(session);
        if (teacher.getRole() != User.Role.ADMIN && !exam.getTeacher().getId().equals(teacher.getId())) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa đề thi này.");
            return "redirect:/teacher/exams";
        }
        List<ExamAttempt> attempts = attemptRepo.findByExamOrderByStartTimeDesc(exam);
        if (!attempts.isEmpty()) {
            attemptRepo.deleteAll(attempts);
            attemptRepo.flush();
        }
        String title = exam.getTitle();
        examRepo.delete(exam);
        ra.addFlashAttribute("warningMessage", "Đã xóa đề thi \"" + title + "\".");
        return "redirect:/teacher/exams";
    }

    // ==================== 5. BÀI TẬP VỀ NHÀ (NỘP FILE & PHIẾU TRẮC NGHIỆM TỰ CHẤM)
    // ====================

    private String normalizeAndValidateAnswerKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String[] parts = Arrays.stream(rawKey.toUpperCase().split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        if (parts.length == 0 || parts.length > 100) {
            return null;
        }
        for (String p : parts) {
            if (!Set.of("A", "B", "C", "D").contains(p)) {
                return null;
            }
        }
        return String.join(",", parts);
    }

    @GetMapping("/homeworks")
    @Transactional(readOnly = true)
    public String homeworks(@RequestParam(required = false) Long classId,
            HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Homework> list = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        if (classId != null) {
            if (classId == 0L) {
                list = list.stream().filter(h -> h.getSchoolClass() == null).toList();
            } else {
                list = list.stream()
                        .filter(h -> h.getSchoolClass() != null && h.getSchoolClass().getId().equals(classId))
                        .toList();
            }
        }
        long totalSubs = list.stream().mapToLong(h -> h.getSubmissions().size()).sum();
        long gradedSubs = list.stream().flatMap(h -> h.getSubmissions().stream()).filter(s -> s.getScore() != null)
                .count();

        model.addAttribute("homeworks", list);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("selectedClassId", classId);
        model.addAttribute("totalSubs", totalSubs);
        model.addAttribute("gradedSubs", gradedSubs);
        model.addAttribute("ungradedSubs", totalSubs - gradedSubs);
        return "teacher/homeworks";
    }

    @GetMapping("/homeworks/new")
    @Transactional(readOnly = true)
    public String newHomeworkForm(@RequestParam(required = false) Long classId,
                                  @RequestParam(required = false) Long courseId,
                                  @RequestParam(required = false) Long chapterId,
                                  @RequestParam(required = false) Long lessonId,
                                  HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Course> courses = courseRepo.findByTeacherOrderByCreatedAtDesc(teacher);
        List<Map<String, Object>> courseTree = new ArrayList<>();
        for (Course c : courses) {
            List<Map<String, Object>> chList = new ArrayList<>();
            for (CourseChapter ch : chapterRepo.findByCourseOrderByPositionAsc(c)) {
                List<Map<String, Object>> lsList = new ArrayList<>();
                for (CourseLesson ls : lessonRepo.findByChapterOrderByPositionAsc(ch)) {
                    lsList.add(Map.of("id", ls.getId(), "title", ls.getTitle()));
                }
                chList.add(Map.of("id", ch.getId(), "title", ch.getTitle(), "lessons", lsList));
            }
            Map<String, Object> cMap = new LinkedHashMap<>();
            cMap.put("id", c.getId());
            cMap.put("title", c.getTitle());
            cMap.put("classId", c.getSchoolClass() != null ? c.getSchoolClass().getId() : null);
            cMap.put("chapters", chList);
            courseTree.add(cMap);
        }

        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("courses", courses);
        model.addAttribute("courseTree", courseTree);
        model.addAttribute("selectedClassId", classId);
        model.addAttribute("selectedCourseId", courseId);
        model.addAttribute("selectedChapterId", chapterId);
        model.addAttribute("selectedLessonId", lessonId);
        return "teacher/homework-form";
    }

    @PostMapping("/homeworks")
    public String createHomework(@RequestParam(required = false) String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) Long chapterId,
            @RequestParam(required = false) Long lessonId,
            @RequestParam(required = false) String deadline,
            @RequestParam(defaultValue = "file") String submissionMode,
            @RequestParam(required = false) String answerKey,
            @RequestParam(defaultValue = "false") boolean showAnswerToStudents,
            @RequestParam(required = false) MultipartFile attachmentFile,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        if (title == null || title.trim().isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được để trống.");
            return "redirect:/teacher/homeworks";
        }
        String cleanTitle = title.trim();
        if (cleanTitle.length() > 255) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được vượt quá 255 ký tự.");
            return "redirect:/teacher/homeworks";
        }
        String mode = submissionMode != null ? submissionMode.trim().toLowerCase() : "file";
        if (!"file".equals(mode) && !"answers".equals(mode)) {
            ra.addFlashAttribute("errorMessage", "Hình thức nộp bài không hợp lệ.");
            return "redirect:/teacher/homeworks";
        }

        SchoolClass cls = null;
        if (classId != null) {
            cls = classRepo.findById(classId).orElse(null);
            if (cls == null || !canManageClass(teacher, cls)) {
                ra.addFlashAttribute("errorMessage",
                        "Bạn chỉ được giao bài tập cho lớp học thuộc quyền phụ trách của mình.");
                return "redirect:/teacher/homeworks";
            }
        }

        LocalDateTime dl;
        if (deadline != null && !deadline.isBlank()) {
            try {
                dl = LocalDateTime.parse(deadline.trim());
            } catch (DateTimeParseException ex) {
                ra.addFlashAttribute("errorMessage", "Định dạng hạn nộp không hợp lệ.");
                return "redirect:/teacher/homeworks";
            }
        } else {
            dl = LocalDateTime.now().plusDays(7);
        }

        String cleanKey = null;
        Integer qCount = null;
        if ("answers".equals(mode)) {
            cleanKey = normalizeAndValidateAnswerKey(answerKey);
            if (cleanKey == null) {
                ra.addFlashAttribute("errorMessage",
                        "Đáp án chuẩn không hợp lệ. Vui lòng nhập từ 1 đến 100 đáp án A, B, C hoặc D cách nhau bởi dấu phẩy (VD: A,B,C,D,A).");
                return "redirect:/teacher/homeworks";
            }
            qCount = cleanKey.split(",").length;
        }

        Course linkedCourse = courseId != null ? courseRepo.findById(courseId).orElse(null) : null;
        CourseChapter linkedChapter = chapterId != null ? chapterRepo.findById(chapterId).orElse(null) : null;
        CourseLesson linkedLesson = lessonId != null ? lessonRepo.findById(lessonId).orElse(null) : null;
        if (linkedLesson != null) {
            if (linkedChapter == null) linkedChapter = linkedLesson.getChapter();
            if (linkedCourse == null) linkedCourse = linkedLesson.getCourse();
        } else if (linkedChapter != null && linkedCourse == null) {
            linkedCourse = linkedChapter.getCourse();
        }

        String attachUrl = fileStorageService.store(attachmentFile, "homeworks");

        homeworkRepo.save(Homework.builder()
                .teacher(teacher)
                .schoolClass(cls)
                .course(linkedCourse)
                .chapter(linkedChapter)
                .lesson(linkedLesson)
                .title(cleanTitle)
                .description(description != null ? description.trim() : null)
                .submissionMode(mode)
                .questionCount(qCount)
                .answerKey(cleanKey)
                .showAnswerToStudents(showAnswerToStudents)
                .attachmentUrl(attachUrl)
                .deadline(dl)
                .build());
        ra.addFlashAttribute("successMessage", "Đã giao bài tập mới \"" + cleanTitle + "\".");
        return "redirect:/teacher/homeworks";
    }

    @GetMapping("/homeworks/{id}")
    @Transactional(readOnly = true)
    public String homeworkDetail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xem hoặc quản lý bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        List<HomeworkSubmission> submissions = submissionRepo.findByHomeworkOrderBySubmitTimeDesc(hw);
        model.addAttribute("homework", hw);
        model.addAttribute("submissions", submissions);
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        return "teacher/homework-detail";
    }

    @PostMapping("/homeworks/{id}/update")
    @Transactional
    public String updateHomework(@PathVariable Long id,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) String deadline,
            @RequestParam(required = false) String submissionMode,
            @RequestParam(required = false) String answerKey,
            @RequestParam(defaultValue = "false") boolean showAnswerToStudents,
            @RequestParam(required = false) MultipartFile attachmentFile,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền chỉnh sửa bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        if (title == null || title.trim().isEmpty()) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được để trống.");
            return "redirect:/teacher/homeworks/" + id;
        }
        String cleanTitle = title.trim();
        if (cleanTitle.length() > 255) {
            ra.addFlashAttribute("errorMessage", "Tiêu đề bài tập không được vượt quá 255 ký tự.");
            return "redirect:/teacher/homeworks/" + id;
        }

        SchoolClass cls = null;
        if (classId != null) {
            cls = classRepo.findById(classId).orElse(null);
            if (cls == null || !canManageClass(teacher, cls)) {
                ra.addFlashAttribute("errorMessage",
                        "Bạn chỉ được gán bài tập cho lớp học thuộc quyền phụ trách của mình.");
                return "redirect:/teacher/homeworks/" + id;
            }
        }

        if (deadline != null && !deadline.isBlank()) {
            try {
                hw.setDeadline(LocalDateTime.parse(deadline.trim()));
            } catch (DateTimeParseException ex) {
                ra.addFlashAttribute("errorMessage", "Định dạng hạn nộp không hợp lệ.");
                return "redirect:/teacher/homeworks/" + id;
            }
        }

        boolean hasSubmissions = submissionRepo.countByHomework(hw) > 0;
        if (hasSubmissions) {
            if (submissionMode != null && !submissionMode.trim().equalsIgnoreCase(hw.getSubmissionMode())) {
                ra.addFlashAttribute("errorMessage",
                        "Bài tập đã có học sinh nộp bài nên không thể thay đổi hình thức nộp để bảo toàn kết quả.");
                return "redirect:/teacher/homeworks/" + id;
            }
            if ("answers".equalsIgnoreCase(hw.getSubmissionMode()) && answerKey != null && !answerKey.isBlank()) {
                String normalized = normalizeAndValidateAnswerKey(answerKey);
                if (normalized == null || !normalized.equalsIgnoreCase(hw.getAnswerKey())) {
                    ra.addFlashAttribute("errorMessage",
                            "Bài tập đã có học sinh nộp bài nên không thể thay đổi đáp án chuẩn để tránh sai lệch điểm số.");
                    return "redirect:/teacher/homeworks/" + id;
                }
            }
        } else {
            String mode = (submissionMode != null && !submissionMode.isBlank())
                    ? submissionMode.trim().toLowerCase()
                    : hw.getSubmissionMode();
            if (!"file".equals(mode) && !"answers".equals(mode)) {
                ra.addFlashAttribute("errorMessage", "Hình thức nộp bài không hợp lệ.");
                return "redirect:/teacher/homeworks/" + id;
            }
            if ("answers".equals(mode)) {
                String cleanKey = normalizeAndValidateAnswerKey(answerKey);
                if (cleanKey == null) {
                    ra.addFlashAttribute("errorMessage",
                            "Đáp án chuẩn không hợp lệ. Vui lòng nhập từ 1 đến 100 đáp án A, B, C hoặc D cách nhau bởi dấu phẩy.");
                    return "redirect:/teacher/homeworks/" + id;
                }
                hw.setSubmissionMode("answers");
                hw.setAnswerKey(cleanKey);
                hw.setQuestionCount(cleanKey.split(",").length);
            } else {
                hw.setSubmissionMode("file");
                hw.setAnswerKey(null);
                hw.setQuestionCount(null);
            }
        }

        String attachUrl = fileStorageService.store(attachmentFile, "homeworks");
        if (attachUrl != null) {
            hw.setAttachmentUrl(attachUrl);
        }

        hw.setTitle(cleanTitle);
        hw.setDescription(description != null ? description.trim() : null);
        hw.setSchoolClass(cls);
        hw.setShowAnswerToStudents(showAnswerToStudents);
        homeworkRepo.save(hw);

        ra.addFlashAttribute("successMessage", "Đã cập nhật bài tập \"" + hw.getTitle() + "\".");
        return "redirect:/teacher/homeworks/" + id;
    }

    @PostMapping("/submissions/{subId}/grade")
    @Transactional
    public String gradeSubmission(@PathVariable Long subId,
            @RequestParam(required = false) Double score,
            @RequestParam(required = false) String feedback,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        HomeworkSubmission sub = submissionRepo.findById(subId).orElse(null);
        if (sub == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài nộp.");
            return "redirect:/teacher/homeworks";
        }
        Homework hw = sub.getHomework();
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage",
                    "Bạn không có quyền chấm điểm bài nộp thuộc bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        if (score == null || Double.isNaN(score) || Double.isInfinite(score) || score < 0.0 || score > 10.0) {
            ra.addFlashAttribute("errorMessage", "Điểm số không hợp lệ. Vui lòng nhập điểm từ 0 đến 10.");
            return "redirect:/teacher/homeworks/" + hw.getId();
        }
        double cleanScore = Math.round(score * 100.0) / 100.0;
        sub.setScore(cleanScore);
        sub.setTeacherFeedback(feedback != null ? feedback.trim() : null);
        submissionRepo.save(sub);
        ra.addFlashAttribute("successMessage",
                "Đã lưu điểm " + cleanScore + "/10 cho học sinh " + sub.getStudent().getFullName() + ".");
        return "redirect:/teacher/homeworks/" + hw.getId();
    }

    @PostMapping("/homeworks/{id}/delete")
    @Transactional
    public String deleteHomework(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Homework hw = homeworkRepo.findById(id).orElse(null);
        if (hw == null) {
            ra.addFlashAttribute("errorMessage", "Không tìm thấy bài tập.");
            return "redirect:/teacher/homeworks";
        }
        if (!canManageHomework(teacher, hw)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa bài tập của giáo viên khác.");
            return "redirect:/teacher/homeworks";
        }
        long subCount = submissionRepo.countByHomework(hw);
        if (subCount > 0) {
            ra.addFlashAttribute("warningMessage",
                    "Không thể xóa bài tập \"" + hw.getTitle() + "\" vì đã có " + subCount
                            + " bài nộp của học sinh. Vui lòng giữ lại hoặc chỉnh sửa để bảo toàn kết quả.");
            return "redirect:/teacher/homeworks";
        }
        String title = hw.getTitle();
        homeworkRepo.delete(hw);
        ra.addFlashAttribute("warningMessage", "Đã xóa bài tập \"" + title + "\".");
        return "redirect:/teacher/homeworks";
    }

    // ==================== 6. KHO HỌC LIỆU & THƯ MỤC ====================

    @GetMapping("/documents")
    @Transactional(readOnly = true)
    public String documents(@RequestParam(required = false) String q,
            @RequestParam(required = false) Long folderId,
            HttpSession session, Model model) {
        User teacher = currentUser(session);
        List<Document> docs = docRepo.findByTeacherOrderByCreatedAtDesc(teacher);

        if (q != null && !q.isBlank()) {
            String kw = q.trim().toLowerCase();
            docs = docs.stream().filter(d -> d.getTitle().toLowerCase().contains(kw)).toList();
        }
        if (folderId != null) {
            docs = docs.stream()
                    .filter(d -> d.getFolder() != null && d.getFolder().getId().equals(folderId))
                    .toList();
        }

        model.addAttribute("documents", docs);
        model.addAttribute("folders", folderRepo.findByTeacherOrderByNameAsc(teacher));
        model.addAttribute("classes", classRepo.findByTeacherOrderByCreatedAtDesc(teacher));
        model.addAttribute("q", q);
        model.addAttribute("selectedFolderId", folderId);
        return "teacher/documents";
    }

    private boolean canManage(Document doc, User user) {
        return user.getRole() == User.Role.ADMIN || doc.getTeacher().getId().equals(user.getId());
    }

    @PostMapping("/folders")
    public String createFolder(@RequestParam String name, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        folderRepo.save(Folder.builder().teacher(teacher).name(name.trim()).build());
        ra.addFlashAttribute("successMessage", "Đã tạo thư mục \"" + name + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/folders/{id}/rename")
    public String renameFolder(@PathVariable Long id, @RequestParam String name,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Folder folder = folderRepo.findById(id).orElse(null);
        if (folder == null || !folder.getTeacher().getId().equals(teacher.getId()) || name.isBlank()) {
            ra.addFlashAttribute("errorMessage", "Không thể đổi tên thư mục.");
            return "redirect:/teacher/documents";
        }
        folder.setName(name.trim());
        folderRepo.save(folder);
        ra.addFlashAttribute("successMessage", "Đã đổi tên thư mục.");
        return "redirect:/teacher/documents?folderId=" + id;
    }

    @PostMapping("/folders/{id}/delete")
    @Transactional
    public String deleteFolder(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Folder folder = folderRepo.findById(id).orElse(null);
        if (folder == null || !folder.getTeacher().getId().equals(teacher.getId())) {
            ra.addFlashAttribute("errorMessage", "Không thể xóa thư mục này.");
            return "redirect:/teacher/documents";
        }
        List<Document> inside = docRepo.findByFolder(folder);
        inside.forEach(d -> d.setFolder(null)); // giữ lại tài liệu, chỉ bỏ khỏi thư mục
        docRepo.saveAll(inside);
        folderRepo.delete(folder);
        ra.addFlashAttribute("warningMessage", "Đã xóa thư mục (tài liệu bên trong được giữ lại).");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents")
    public String uploadDocument(@RequestParam String title,
            @RequestParam(required = false) MultipartFile file,
            @RequestParam(required = false) String externalUrl,
            @RequestParam(required = false) Long folderId,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "false") boolean isPublic,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        String url = fileStorageService.store(file, "documents");
        String fileType = "PDF";
        long fileSize = 0L;

        if (url != null && file != null) {
            fileType = fileStorageService.detectFileType(file.getOriginalFilename());
            fileSize = file.getSize();
        } else if (externalUrl != null && !externalUrl.isBlank()) {
            url = externalUrl.trim();
            fileType = fileStorageService.detectFileType(url);
        } else {
            ra.addFlashAttribute("errorMessage", "Vui lòng chọn tệp tải lên hoặc nhập đường dẫn tài liệu.");
            return "redirect:/teacher/documents";
        }

        Folder folder = folderId != null ? folderRepo.findById(folderId).orElse(null) : null;
        SchoolClass cls = classId != null ? classRepo.findById(classId).orElse(null) : null;

        docRepo.save(Document.builder()
                .teacher(teacher)
                .folder(folder)
                .schoolClass(cls)
                .title(title.trim())
                .fileUrl(url)
                .fileType(fileType)
                .fileSize(fileSize)
                .isPublic(isPublic)
                .build());
        ra.addFlashAttribute("successMessage", "Đã thêm tài liệu \"" + title + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents/{id}/update")
    public String updateDocument(@PathVariable Long id,
            @RequestParam String title,
            @RequestParam(required = false) Long folderId,
            @RequestParam(required = false) Long classId,
            @RequestParam(defaultValue = "false") boolean isPublic,
            HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Document doc = docRepo.findById(id).orElse(null);
        if (doc == null || !canManage(doc, teacher)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền sửa tài liệu này.");
            return "redirect:/teacher/documents";
        }
        doc.setTitle(title.trim());
        doc.setFolder(folderId != null ? folderRepo.findById(folderId).orElse(null) : null);
        doc.setSchoolClass(classId != null ? classRepo.findById(classId).orElse(null) : null);
        doc.setPublic(isPublic);
        docRepo.save(doc);
        ra.addFlashAttribute("successMessage", "Đã cập nhật tài liệu \"" + doc.getTitle() + "\".");
        return "redirect:/teacher/documents";
    }

    @PostMapping("/documents/{id}/delete")
    public String deleteDocument(@PathVariable Long id, HttpSession session, RedirectAttributes ra) {
        User teacher = currentUser(session);
        Document doc = docRepo.findById(id).orElse(null);
        if (doc == null || !canManage(doc, teacher)) {
            ra.addFlashAttribute("errorMessage", "Bạn không có quyền xóa tài liệu này.");
            return "redirect:/teacher/documents";
        }
        fileStorageService.delete(doc.getFileUrl());
        docRepo.delete(doc);
        ra.addFlashAttribute("warningMessage", "Đã xóa tài liệu.");
        return "redirect:/teacher/documents";
    }
}
