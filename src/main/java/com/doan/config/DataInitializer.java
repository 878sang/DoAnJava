package com.doan.config;

import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepo;
    private final SchoolClassRepository classRepo;
    private final FolderRepository folderRepo;
    private final DocumentRepository docRepo;
    private final CourseRepository courseRepo;
    private final CourseChapterRepository chapterRepo;
    private final CourseLessonRepository lessonRepo;
    private final CourseEnrollmentRepository enrollmentRepo;
    private final VideoInteractionRepository interactionRepo;
    private final LessonDiscussionRepository discussionRepo;
    private final ExamRepository examRepo;
    private final QuestionRepository questionRepo;
    private final QuestionOptionRepository optionRepo;
    private final HomeworkRepository homeworkRepo;
    private final SiteSettingRepository settingRepo;
    private final AppNotificationRepository notificationRepo;
    private final NavMenuRepository navMenuRepo;

    @Override
    public void run(String... args) {
        if (userRepo.count() > 0) return;

        // 1. Site Settings & Dynamic Menus
        settingRepo.saveAll(List.of(
                new SiteSetting("site_name", "LearnX"),
                new SiteSetting("site_tagline", "Hệ thống Học tập & Thi trực tuyến"),
                new SiteSetting("primary_color", "#18181B"),
                new SiteSetting("secondary_color", "#2563EB"),
                new SiteSetting("logo_url", ""),
                new SiteSetting("gemini_api_key", "")
        ));

        seedDefaultMenus(navMenuRepo);

        // 2. Demo Users
        User admin = userRepo.save(User.builder()
                .fullName("Quản trị viên Hệ thống")
                .email("admin@learnx.edu.vn")
                .password(PasswordUtil.hash("123456"))
                .phone("0901000001")
                .role(User.Role.ADMIN)
                .build());

        User teacher = userRepo.save(User.builder()
                .fullName("TS. Nguyễn Văn An")
                .email("teacher@learnx.edu.vn")
                .password(PasswordUtil.hash("123456"))
                .phone("0902000002")
                .role(User.Role.TEACHER)
                .build());

        User student = userRepo.save(User.builder()
                .fullName("Trần Minh Anh")
                .email("student@learnx.edu.vn")
                .password(PasswordUtil.hash("123456"))
                .phone("0903000003")
                .role(User.Role.STUDENT)
                .build());

        User student2 = userRepo.save(User.builder()
                .fullName("Lê Hoàng Nam")
                .email("nam.lh@learnx.edu.vn")
                .password(PasswordUtil.hash("123456"))
                .phone("0903000004")
                .role(User.Role.STUDENT)
                .build());

        // 3. Classes
        SchoolClass classJava = SchoolClass.builder()
                .teacher(teacher)
                .className("CNTT K20 - Lập trình Java")
                .academicYear("2026 - 2027")
                .joinCode("JAVA2026")
                .locked(false)
                .build();
        classJava.getStudents().add(student);
        classJava.getStudents().add(student2);
        classJava = classRepo.save(classJava);

        SchoolClass classCsdl = SchoolClass.builder()
                .teacher(teacher)
                .className("CNTT K20 - Cơ sở dữ liệu")
                .academicYear("2026 - 2027")
                .joinCode("CSDL2026")
                .locked(false)
                .build();
        classCsdl.getStudents().add(student);
        classCsdl = classRepo.save(classCsdl);

        // 4. Courses + Chapters + Lessons
        Course courseSpring = courseRepo.save(Course.builder()
                .teacher(teacher)
                .schoolClass(classJava)
                .subjectName("Lập trình Web Java")
                .title("Spring Boot 4 & Thymeleaf Thực chiến")
                .description("Xây dựng ứng dụng web hoàn chỉnh từ JPA, Spring MVC đến giao diện Thymeleaf hiện đại.")
                .isPublic(true)
                .status(Course.Status.PUBLISHED)
                .build());

        CourseChapter ch1 = chapterRepo.save(CourseChapter.builder()
                .course(courseSpring).title("Chương 1: Kiến trúc Spring MVC & JPA").position(1).build());
        CourseChapter ch2 = chapterRepo.save(CourseChapter.builder()
                .course(courseSpring).title("Chương 2: Thymeleaf & Bảo mật phiên làm việc").position(2).build());

        CourseLesson l1 = lessonRepo.save(CourseLesson.builder()
                .course(courseSpring).chapter(ch1)
                .title("Bài 1: Tổng quan Spring Boot & Dependency Injection")
                .content("Trong bài học này, chúng ta tìm hiểu cách Spring IoC Container quản lý Bean, cấu trúc 3 tầng Controller - Service - Repository và cấu hình JPA với Hibernate.")
                .videoType(CourseLesson.VideoType.YOUTUBE)
                .videoUrl("https://www.youtube.com/watch?v=9SGDpanrc8U")
                .durationSeconds(720)
                .preventSkip(true)
                .position(1)
                .build());

        lessonRepo.save(CourseLesson.builder()
                .course(courseSpring).chapter(ch1)
                .title("Bài 2: Thiết kế Entity & Spring Data JPA")
                .content("Cách ánh xạ quan hệ OneToMany, ManyToOne, ManyToMany và viết truy vấn tối ưu với JpaRepository.")
                .videoType(CourseLesson.VideoType.YOUTUBE)
                .videoUrl("https://www.youtube.com/watch?v=8SGI_XS5OPw")
                .durationSeconds(840)
                .preventSkip(false)
                .position(2)
                .build());

        lessonRepo.save(CourseLesson.builder()
                .course(courseSpring).chapter(ch2)
                .title("Bài 3: Tái sử dụng giao diện với Thymeleaf Fragments")
                .content("Tách header, sidebar, footer thành các fragment chuẩn và truyền tham số động từ Controller.")
                .videoType(CourseLesson.VideoType.YOUTUBE)
                .videoUrl("https://www.youtube.com/watch?v=vtPkZShrvXQ")
                .durationSeconds(600)
                .preventSkip(false)
                .position(1)
                .build());

        enrollmentRepo.save(CourseEnrollment.builder().course(courseSpring).student(student).build());

        interactionRepo.save(VideoInteraction.builder()
                .lesson(l1)
                .timestampSeconds(15)
                .question("Annotation nào đánh dấu một lớp là tầng xử lý HTTP Request trong Spring MVC?")
                .optionsText("@Repository|@Controller|@Entity|@Configuration")
                .correctAnswer("@Controller")
                .explanation("@Controller (hoặc @RestController) dùng để tiếp nhận và điều hướng các HTTP Request.")
                .build());

        LessonDiscussion rootDisc = discussionRepo.save(LessonDiscussion.builder()
                .course(courseSpring).lesson(l1).user(student)
                .videoTimestampSeconds(125)
                .content("Thầy cho em hỏi khi nào nên dùng FetchType.LAZY thay cho EAGER trong JPA ạ?")
                .pinned(true).resolved(true).build());
        discussionRepo.save(LessonDiscussion.builder()
                .course(courseSpring).lesson(l1).user(teacher).parent(rootDisc)
                .content("Em nên mặc định dùng LAZY cho các quan hệ @OneToMany và @ManyToOne để tránh lỗi N+1 query nhé.")
                .build());

        Course courseDb = courseRepo.save(Course.builder()
                .teacher(teacher)
                .schoolClass(classCsdl)
                .subjectName("Cơ sở dữ liệu")
                .title("Thiết kế & Tối ưu SQL nâng cao")
                .description("Thực hành thiết kế ERD, chuẩn hóa dữ liệu và tối ưu hóa chỉ mục Index.")
                .isPublic(true)
                .status(Course.Status.PUBLISHED)
                .build());
        CourseChapter dbCh1 = chapterRepo.save(CourseChapter.builder()
                .course(courseDb).title("Chương 1: Mô hình quan hệ & Chuẩn hóa").position(1).build());
        lessonRepo.save(CourseLesson.builder()
                .course(courseDb).chapter(dbCh1)
                .title("Bài 1: Khóa chính, Khóa ngoại và Ràng buộc toàn vẹn")
                .content("Tìm hiểu các loại khóa và cách đảm bảo tính toàn vẹn tham chiếu trong hệ quản trị CSDL.")
                .videoType(CourseLesson.VideoType.YOUTUBE)
                .videoUrl("https://www.youtube.com/watch?v=HXV3zeQKqGY")
                .durationSeconds(680).position(1).build());

        // 5. Folders & Documents (gắn cả tài liệu đính kèm bài giảng l1)
        Folder fJava = folderRepo.save(Folder.builder().teacher(teacher).schoolClass(classJava).name("Bài giảng Spring Boot").build());
        Folder fExam = folderRepo.save(Folder.builder().teacher(teacher).name("Đề cương ôn tập").build());

        docRepo.saveAll(List.of(
                Document.builder().teacher(teacher).folder(fJava).schoolClass(classJava).course(courseSpring).lesson(l1)
                        .title("Giáo trình Spring Boot & Thymeleaf Toàn tập.pdf")
                        .fileUrl("https://docs.spring.io/spring-boot/index.html")
                        .fileType("PDF").fileSize(4_915_200L).isPublic(true).build(),
                Document.builder().teacher(teacher).folder(fExam).schoolClass(classJava)
                        .title("Đề cương ôn tập Lập trình Hướng đối tượng.docx")
                        .fileUrl("https://spring.io/guides")
                        .fileType("WORD").fileSize(1_433_600L).isPublic(true).build(),
                Document.builder().teacher(teacher).folder(fJava).schoolClass(classCsdl)
                        .title("Slide Chuẩn hóa Cơ sở dữ liệu 3NF & BCNF.pptx")
                        .fileUrl("https://www.postgresql.org/docs/")
                        .fileType("SLIDE").fileSize(6_291_456L).isPublic(true).build(),
                Document.builder().teacher(teacher).schoolClass(classJava)
                        .title("Bảng phân công nhóm Đồ án Chuyên ngành.xlsx")
                        .fileUrl("https://spring.io")
                        .fileType("EXCEL").fileSize(524_288L).isPublic(false).build()
        ));

        // 6. Exams + Questions + Options (gắn đề ôn luyện vào bài giảng l1)
        Exam exam1 = examRepo.save(Exam.builder()
                .teacher(teacher).schoolClass(classJava).course(courseSpring).lesson(l1)
                .title("Kiểm tra giữa kỳ — Java Spring Boot & JPA")
                .type(Exam.ExamType.EXAM)
                .duration(30).maxAttempts(2)
                .status(Exam.Status.PUBLISHED)
                .strict(true).showResults(true).shuffleQuestions(true)
                .build());

        Question q1 = questionRepo.save(Question.builder()
                .exam(exam1)
                .content("Annotation nào được dùng để tiêm phụ thuộc (Dependency Injection) trong Spring?")
                .explanation("@Autowired hoặc tiêm qua constructor (với Lombok @RequiredArgsConstructor) là cách chuẩn trong Spring.")
                .score(2.5).questionType(Question.QuestionType.SINGLE_CHOICE).build());
        optionRepo.saveAll(List.of(
                QuestionOption.builder().question(q1).content("@Autowired").correct(true).build(),
                QuestionOption.builder().question(q1).content("@Table").correct(false).build(),
                QuestionOption.builder().question(q1).content("@Entity").correct(false).build(),
                QuestionOption.builder().question(q1).content("@RequestParam").correct(false).build()
        ));

        Question q2 = questionRepo.save(Question.builder()
                .exam(exam1)
                .content("Trong Thymeleaf, thuộc tính nào dùng để lặp qua một danh sách phần tử?")
                .explanation("th:each dùng để duyệt qua Collection/List trong template Thymeleaf.")
                .score(2.5).questionType(Question.QuestionType.SINGLE_CHOICE).build());
        optionRepo.saveAll(List.of(
                QuestionOption.builder().question(q2).content("th:for").correct(false).build(),
                QuestionOption.builder().question(q2).content("th:each").correct(true).build(),
                QuestionOption.builder().question(q2).content("th:loop").correct(false).build(),
                QuestionOption.builder().question(q2).content("th:repeat").correct(false).build()
        ));

        Question q3 = questionRepo.save(Question.builder()
                .exam(exam1)
                .content("Chọn các HTTP Method chuẩn thường dùng trong RESTful API:")
                .explanation("GET, POST, PUT, DELETE là 4 phương thức CRUD phổ biến nhất.")
                .score(2.5).questionType(Question.QuestionType.MULTI_CHOICE).build());
        optionRepo.saveAll(List.of(
                QuestionOption.builder().question(q3).content("GET").correct(true).build(),
                QuestionOption.builder().question(q3).content("POST").correct(true).build(),
                QuestionOption.builder().question(q3).content("FETCH").correct(false).build(),
                QuestionOption.builder().question(q3).content("DELETE").correct(true).build()
        ));

        Question q4 = questionRepo.save(Question.builder()
                .exam(exam1)
                .content("Interface nào trong Spring Data JPA cung cấp sẵn các phương thức CRUD và phân trang?")
                .explanation("JpaRepository kế thừa ListCrudRepository và PagingAndSortingRepository.")
                .score(2.5).questionType(Question.QuestionType.SINGLE_CHOICE).build());
        optionRepo.saveAll(List.of(
                QuestionOption.builder().question(q4).content("JpaRepository").correct(true).build(),
                QuestionOption.builder().question(q4).content("EntityManagerFactory").correct(false).build(),
                QuestionOption.builder().question(q4).content("JdbcDriver").correct(false).build(),
                QuestionOption.builder().question(q4).content("RestTemplate").correct(false).build()
        ));

        Exam practice1 = examRepo.save(Exam.builder()
                .teacher(teacher).schoolClass(classCsdl)
                .title("Ôn luyện nhanh: SQL & Chuẩn hóa CSDL")
                .type(Exam.ExamType.PRACTICE)
                .duration(15).maxAttempts(5)
                .status(Exam.Status.PUBLISHED)
                .strict(false).showResults(true)
                .build());
        Question pq1 = questionRepo.save(Question.builder()
                .exam(practice1)
                .content("Câu lệnh SQL nào dùng để lọc dữ liệu sau khi đã gom nhóm bằng GROUP BY?")
                .explanation("HAVING dùng để đặt điều kiện lọc trên các nhóm dữ liệu sau GROUP BY.")
                .score(5.0).questionType(Question.QuestionType.SINGLE_CHOICE).build());
        optionRepo.saveAll(List.of(
                QuestionOption.builder().question(pq1).content("WHERE").correct(false).build(),
                QuestionOption.builder().question(pq1).content("HAVING").correct(true).build(),
                QuestionOption.builder().question(pq1).content("ORDER BY").correct(false).build(),
                QuestionOption.builder().question(pq1).content("DISTINCT").correct(false).build()
        ));

        // 7. Homeworks (gồm cả chế độ Nộp file và chế độ Phiếu trả lời trắc nghiệm tự chấm!)
        homeworkRepo.saveAll(List.of(
                Homework.builder().teacher(teacher).schoolClass(classJava)
                        .title("Bài tập tuần 4: Xây dựng CRUD Quản lý Sinh viên với Spring Boot")
                        .description("Sinh viên hoàn thiện chức năng thêm, sửa, xóa và tìm kiếm sinh viên sử dụng Spring Data JPA + Thymeleaf. Nộp file nén ZIP hoặc link GitHub kèm mô tả.")
                        .submissionMode("file")
                        .deadline(LocalDateTime.now().plusDays(5))
                        .build(),
                Homework.builder().teacher(teacher).schoolClass(classJava)
                        .title("Phiếu trắc nghiệm nhanh: Ôn tập Annotation Spring MVC (5 câu)")
                        .description("Điền đáp án A, B, C hoặc D cho 5 câu hỏi trong tờ phiếu bài tập thầy đã phát trên lớp. Hệ thống tự động chấm điểm ngay sau khi nộp.")
                        .submissionMode("answers")
                        .questionCount(5)
                        .answerKey("A,B,C,D,A")
                        .showAnswerToStudents(true)
                        .deadline(LocalDateTime.now().plusDays(4))
                        .build(),
                Homework.builder().teacher(teacher).schoolClass(classCsdl)
                        .title("Bài tập thực hành: Thiết kế sơ đồ ERD Hệ thống Thư viện")
                        .description("Vẽ sơ đồ ERD đầy đủ các thực thể, khóa chính, khóa ngoại và xuất file PDF nộp trước hạn.")
                        .submissionMode("file")
                        .deadline(LocalDateTime.now().plusDays(3))
                        .build()
        ));

        // 8. Notifications
        notificationRepo.saveAll(List.of(
                AppNotification.builder().user(student).sender(teacher).type("EXAM")
                        .title("Đề thi mới: Kiểm tra giữa kỳ Java Spring Boot")
                        .message("TS. Nguyễn Văn An đã mở đề thi cho lớp CNTT K20.")
                        .link("/student/exams").build(),
                AppNotification.builder().user(student).sender(teacher).type("HOMEWORK")
                        .title("Phiếu bài tập trắc nghiệm mới")
                        .message("Phiếu trắc nghiệm nhanh: Ôn tập Annotation Spring MVC (5 câu).")
                        .link("/student/homeworks").build(),
                AppNotification.builder().user(teacher).sender(student).type("DISCUSSION")
                        .title("Thảo luận mới trong bài giảng")
                        .message("Trần Minh Anh đã đặt câu hỏi tại Bài 1.")
                        .link("/teacher/courses").build(),
                AppNotification.builder().user(admin).type("SYSTEM")
                        .title("Hệ thống LearnX đã sẵn sàng")
                        .message("Dữ liệu khởi tạo mẫu đã được nạp thành công.")
                        .link("/admin/dashboard").build()
        ));
    }

    public static void seedDefaultMenus(NavMenuRepository navMenuRepo) {
        navMenuRepo.deleteAll();
        navMenuRepo.saveAll(List.of(
                // STUDENT
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(0).title("Khóa học & Video").url("/student/courses").icon("play-square").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(1).title("Kỳ thi & Ôn luyện").url("/student/exams").icon("file-check-2").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(2).title("Bài tập về nhà").url("/student/homeworks").icon("clipboard-list").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(3).title("Lớp học của tôi").url("/student/classes").icon("users").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(4).title("Kho học liệu").url("/student/documents").icon("book-open").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(5).title("Kết quả & Thống kê").url("/student/stats").icon("bar-chart-3").active(true).build(),
                NavMenu.builder().role(User.Role.STUDENT).sortOrder(6).title("Thông báo").url("/notifications").icon("bell").active(true).build(),
                // TEACHER
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(0).title("Tổng quan").url("/teacher/dashboard").icon("layout-grid").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(1).title("Khóa học & Video").url("/teacher/courses").icon("play-square").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(2).title("Đề thi & Ôn luyện").url("/teacher/exams").icon("file-check-2").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(3).title("Bài tập về nhà").url("/teacher/homeworks").icon("clipboard-list").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(4).title("Lớp & Học sinh").url("/teacher/classes").icon("users").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(5).title("Kho học liệu").url("/teacher/documents").icon("folder-open").active(true).build(),
                NavMenu.builder().role(User.Role.TEACHER).sortOrder(6).title("Thông báo").url("/notifications").icon("bell").active(true).build()
        ));
    }
}
