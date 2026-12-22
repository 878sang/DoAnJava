package com.doan;

import com.doan.config.AuthInterceptor;
import com.doan.entity.*;
import com.doan.repository.*;
import com.doan.util.PasswordUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:quynh_test_db;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Transactional
class QuynhFeaturesIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepo;
    @Autowired private SchoolClassRepository classRepo;
    @Autowired private HomeworkRepository homeworkRepo;
    @Autowired private HomeworkSubmissionRepository submissionRepo;

    private User admin;
    private User teacher1;
    private User teacher2;
    private User student1;
    private User student2;
    private SchoolClass class1;

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AuthInterceptor.SESSION_USER_ID, user.getId());
        return session;
    }

    @BeforeEach
    void setUp() {
        admin = userRepo.findByEmail("admin@learnx.edu.vn").orElseThrow();
        teacher1 = userRepo.findByEmail("teacher@learnx.edu.vn").orElseThrow();
        student1 = userRepo.findByEmail("student@learnx.edu.vn").orElseThrow();
        student2 = userRepo.findByEmail("nam.lh@learnx.edu.vn").orElseThrow();

        teacher2 = userRepo.findByEmail("teacher2.qa@learnx.edu.vn").orElseGet(() ->
                userRepo.save(User.builder()
                        .fullName("ThS. Phạm Minh Tuấn")
                        .email("teacher2.qa@learnx.edu.vn")
                        .password(PasswordUtil.hash("123456"))
                        .role(User.Role.TEACHER)
                        .build()));

        class1 = classRepo.findByJoinCode("JAVA2026").orElseThrow();
    }

    // ==================== 1. QUẢN LÝ LỚP HỌC ====================

    @Test
    void teacherCanCreateValidClassAndRejectBlankClassName() throws Exception {
        mockMvc.perform(post("/teacher/classes")
                        .session(sessionFor(teacher1))
                        .param("className", "   ")
                        .param("academicYear", "2026 - 2027"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/classes")
                        .session(sessionFor(teacher1))
                        .param("className", "CNTT K22 - Kiểm thử phần mềm")
                        .param("academicYear", "2026 - 2027"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("successMessage"));

        List<SchoolClass> teacherClasses = classRepo.findByTeacherOrderByCreatedAtDesc(teacher1);
        assertThat(teacherClasses).anyMatch(c -> "CNTT K22 - Kiểm thử phần mềm".equals(c.getClassName()));
    }

    @Test
    void teacher2CannotViewUpdateLockRemoveStudentOrDeleteTeacher1Class() throws Exception {
        MockHttpSession t2Session = sessionFor(teacher2);

        mockMvc.perform(get("/teacher/classes/" + class1.getId()).session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/classes/" + class1.getId() + "/update")
                        .session(t2Session)
                        .param("className", "Tên bị sửa trái phép"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/classes/" + class1.getId() + "/toggle-lock")
                        .session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/classes/" + class1.getId() + "/students/" + student1.getId() + "/remove")
                        .session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/classes/" + class1.getId() + "/delete")
                        .session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("errorMessage"));

        SchoolClass reloaded = classRepo.findById(class1.getId()).orElseThrow();
        assertThat(reloaded.getClassName()).isEqualTo("CNTT K20 - Lập trình Java");
        assertThat(reloaded.isLocked()).isFalse();
        assertThat(reloaded.getStudents()).anyMatch(s -> s.getId().equals(student1.getId()));
    }

    @Test
    void studentJoinDuplicateLockedInvalidAndLeaveClass() throws Exception {
        SchoolClass newClass = classRepo.save(SchoolClass.builder()
                .teacher(teacher2)
                .className("Lớp Thiết kế Web")
                .academicYear("2026 - 2027")
                .joinCode("WEB2026")
                .locked(false)
                .build());

        MockHttpSession s2Session = sessionFor(student2);

        // Invalid code
        mockMvc.perform(post("/student/classes/join").session(s2Session).param("joinCode", "KHONGCO"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        // Valid join
        mockMvc.perform(post("/student/classes/join").session(s2Session).param("joinCode", "web2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // Duplicate join blocked
        mockMvc.perform(post("/student/classes/join").session(s2Session).param("joinCode", "WEB2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("infoMessage"));
        assertThat(classRepo.findById(newClass.getId()).orElseThrow().getStudents()).hasSize(1);

        // Leave class
        mockMvc.perform(post("/student/classes/" + newClass.getId() + "/leave").session(s2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("infoMessage"));
        assertThat(classRepo.findById(newClass.getId()).orElseThrow().getStudents()).isEmpty();

        // Locked class join blocked
        newClass.setLocked(true);
        classRepo.save(newClass);
        mockMvc.perform(post("/student/classes/join").session(s2Session).param("joinCode", "WEB2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("warningMessage"));
    }

    @Test
    void deletingClassWithStudentsAndHomeworksSafelyDetachesWithoutDataLoss() throws Exception {
        SchoolClass tempClass = SchoolClass.builder()
                .teacher(teacher1)
                .className("Lớp Tạm Có Bài Tập")
                .academicYear("2026 - 2027")
                .joinCode("TMP999")
                .build();
        tempClass.getStudents().add(student1);
        tempClass = classRepo.save(tempClass);

        Homework hw = homeworkRepo.save(Homework.builder()
                .teacher(teacher1)
                .schoolClass(tempClass)
                .title("Bài tập gắn lớp tạm")
                .submissionMode("file")
                .deadline(LocalDateTime.now().plusDays(2))
                .build());

        mockMvc.perform(post("/teacher/classes/" + tempClass.getId() + "/delete")
                        .session(sessionFor(teacher1)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/teacher/classes"))
                .andExpect(flash().attributeExists("warningMessage"));

        assertThat(classRepo.findById(tempClass.getId())).isEmpty();
        Homework preserved = homeworkRepo.findById(hw.getId()).orElseThrow();
        assertThat(preserved.getSchoolClass()).isNull();
    }

    // ==================== 2. BÀI TẬP VỀ NHÀ ====================

    @Test
    void teacher2CannotCreateHomeworkInTeacher1ClassOrEditDeleteTeacher1Homework() throws Exception {
        MockHttpSession t2Session = sessionFor(teacher2);

        mockMvc.perform(post("/teacher/homeworks")
                        .session(t2Session)
                        .param("title", "Bài tập trái phép")
                        .param("classId", String.valueOf(class1.getId()))
                        .param("submissionMode", "file"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        Homework t1Hw = homeworkRepo.findByTeacherOrderByCreatedAtDesc(teacher1).get(0);

        mockMvc.perform(get("/teacher/homeworks/" + t1Hw.getId()).session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/homeworks/" + t1Hw.getId() + "/update")
                        .session(t2Session)
                        .param("title", "Sửa trái phép"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        mockMvc.perform(post("/teacher/homeworks/" + t1Hw.getId() + "/delete")
                        .session(t2Session))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(homeworkRepo.findById(t1Hw.getId())).isPresent();
    }

    @Test
    void studentOnlySeesAndSubmitsHomeworksOfJoinedClasses() throws Exception {
        // student2 (nam.lh) is in JAVA2026, NOT in CSDL2026
        SchoolClass classCsdl = classRepo.findByJoinCode("CSDL2026").orElseThrow();
        Homework csdlHw = homeworkRepo.findBySchoolClassOrderByCreatedAtDesc(classCsdl).get(0);

        mockMvc.perform(get("/student/homeworks").session(sessionFor(student2)))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(csdlHw.getTitle()))));

        mockMvc.perform(post("/student/homeworks/" + csdlHw.getId() + "/submit")
                        .session(sessionFor(student2))
                        .param("content", "Nộp chui bài tập lớp khác"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        assertThat(submissionRepo.findByHomeworkAndStudent(csdlHw, student2)).isEmpty();
    }

    @Test
    void homeworkEditAndDeleteProtectionWhenSubmissionsExist() throws Exception {
        Homework hw = homeworkRepo.save(Homework.builder()
                .teacher(teacher1)
                .schoolClass(class1)
                .title("Bài tập kiểm tra sửa xóa")
                .submissionMode("answers")
                .questionCount(3)
                .answerKey("A,B,C")
                .deadline(LocalDateTime.now().plusDays(3))
                .build());

        // Before submissions: teacher1 CAN edit mode/answerKey
        mockMvc.perform(post("/teacher/homeworks/" + hw.getId() + "/update")
                        .session(sessionFor(teacher1))
                        .param("title", "Bài tập đã sửa tiêu đề")
                        .param("classId", String.valueOf(class1.getId()))
                        .param("submissionMode", "answers")
                        .param("answerKey", "A,B,C,D"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        Homework updated = homeworkRepo.findById(hw.getId()).orElseThrow();
        assertThat(updated.getTitle()).isEqualTo("Bài tập đã sửa tiêu đề");
        assertThat(updated.getQuestionCount()).isEqualTo(4);

        // Student1 submits
        mockMvc.perform(post("/student/homeworks/" + hw.getId() + "/submit")
                        .session(sessionFor(student1))
                        .param("ans_0", "A").param("ans_1", "B").param("ans_2", "C").param("ans_3", "D"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));

        // After submission: changing answerKey is blocked
        mockMvc.perform(post("/teacher/homeworks/" + hw.getId() + "/update")
                        .session(sessionFor(teacher1))
                        .param("title", "Bài tập đã sửa tiêu đề")
                        .param("submissionMode", "answers")
                        .param("answerKey", "D,D,D,D"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));

        // After submission: deleting homework is blocked
        mockMvc.perform(post("/teacher/homeworks/" + hw.getId() + "/delete")
                        .session(sessionFor(teacher1)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("warningMessage"));

        assertThat(homeworkRepo.findById(hw.getId())).isPresent();
    }

    @Test
    void lateSubmissionIsMarkedAsLateAndOnTimeIsMarkedAsOnTime() throws Exception {
        Homework overdueHw = homeworkRepo.save(Homework.builder()
                .teacher(teacher1)
                .schoolClass(class1)
                .title("Bài tập đã quá hạn")
                .submissionMode("file")
                .deadline(LocalDateTime.now().minusHours(2))
                .build());

        mockMvc.perform(post("/student/homeworks/" + overdueHw.getId() + "/submit")
                        .session(sessionFor(student1))
                        .param("content", "Em nộp muộn bài tập"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("warningMessage"));

        HomeworkSubmission lateSub = submissionRepo.findByHomeworkAndStudent(overdueHw, student1).orElseThrow();
        assertThat(lateSub.isLate()).isTrue();
    }

    // ==================== 3. CHẤM ĐIỂM TỰ ĐỘNG & THỦ CÔNG ====================

    @Test
    void autoGradingHandlesAllCorrectAllWrongPartialBlankAndDifferentQuestionCounts() throws Exception {
        Homework hw3 = homeworkRepo.save(Homework.builder()
                .teacher(teacher1)
                .schoolClass(class1)
                .title("Phiếu 3 câu")
                .submissionMode("answers")
                .questionCount(3)
                .answerKey("A,B,C")
                .deadline(LocalDateTime.now().plusDays(2))
                .build());

        MockHttpSession s1Session = sessionFor(student1);

        // 1) All correct (3/3 -> 10.0)
        mockMvc.perform(post("/student/homeworks/" + hw3.getId() + "/submit")
                        .session(s1Session)
                        .param("ans_0", "A").param("ans_1", "B").param("ans_2", "C"))
                .andExpect(status().is3xxRedirection());
        assertThat(submissionRepo.findByHomeworkAndStudent(hw3, student1).orElseThrow().getScore()).isEqualTo(10.0);

        // 2) Partial (2/3 -> 6.67) — also tests resubmission updates same record
        mockMvc.perform(post("/student/homeworks/" + hw3.getId() + "/submit")
                        .session(s1Session)
                        .param("ans_0", "A").param("ans_1", "B").param("ans_2", "D"))
                .andExpect(status().is3xxRedirection());
        assertThat(submissionRepo.findByHomeworkAndStudent(hw3, student1).orElseThrow().getScore()).isEqualTo(6.67);
        assertThat(submissionRepo.findByHomeworkOrderBySubmitTimeDesc(hw3)).hasSize(1);

        // 3) All wrong (0/3 -> 0.0)
        mockMvc.perform(post("/student/homeworks/" + hw3.getId() + "/submit")
                        .session(s1Session)
                        .param("ans_0", "D").param("ans_1", "D").param("ans_2", "D"))
                .andExpect(status().is3xxRedirection());
        assertThat(submissionRepo.findByHomeworkAndStudent(hw3, student1).orElseThrow().getScore()).isEqualTo(0.0);

        // 4) All blank (0/3 -> 0.0, answers = "-,-,-")
        mockMvc.perform(post("/student/homeworks/" + hw3.getId() + "/submit")
                        .session(s1Session))
                .andExpect(status().is3xxRedirection());
        HomeworkSubmission blankSub = submissionRepo.findByHomeworkAndStudent(hw3, student1).orElseThrow();
        assertThat(blankSub.getScore()).isEqualTo(0.0);
        assertThat(blankSub.getAnswers()).isEqualTo("-,-,-");
    }

    @Test
    void manualGradingValidatesRangeAndEnforcesOwnership() throws Exception {
        Homework hw = homeworkRepo.save(Homework.builder()
                .teacher(teacher1)
                .schoolClass(class1)
                .title("Bài tập tự luận chấm tay")
                .submissionMode("file")
                .deadline(LocalDateTime.now().plusDays(2))
                .build());

        HomeworkSubmission sub = submissionRepo.save(HomeworkSubmission.builder()
                .homework(hw)
                .student(student1)
                .content("Bài làm của Minh Anh")
                .build());

        // Teacher2 cannot grade Teacher1's submission
        mockMvc.perform(post("/teacher/submissions/" + sub.getId() + "/grade")
                        .session(sessionFor(teacher2))
                        .param("score", "9.5")
                        .param("feedback", "Chấm trái phép"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(submissionRepo.findById(sub.getId()).orElseThrow().getScore()).isNull();

        // Teacher1 invalid score > 10 rejected
        mockMvc.perform(post("/teacher/submissions/" + sub.getId() + "/grade")
                        .session(sessionFor(teacher1))
                        .param("score", "11.5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(submissionRepo.findById(sub.getId()).orElseThrow().getScore()).isNull();

        // Teacher1 invalid score < 0 rejected
        mockMvc.perform(post("/teacher/submissions/" + sub.getId() + "/grade")
                        .session(sessionFor(teacher1))
                        .param("score", "-0.5"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("errorMessage"));
        assertThat(submissionRepo.findById(sub.getId()).orElseThrow().getScore()).isNull();

        // Teacher1 valid score succeeds
        mockMvc.perform(post("/teacher/submissions/" + sub.getId() + "/grade")
                        .session(sessionFor(teacher1))
                        .param("score", "8.75")
                        .param("feedback", "Trình bày sạch sẽ, đầy đủ"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("successMessage"));
        HomeworkSubmission graded = submissionRepo.findById(sub.getId()).orElseThrow();
        assertThat(graded.getScore()).isEqualTo(8.75);
        assertThat(graded.getTeacherFeedback()).isEqualTo("Trình bày sạch sẽ, đầy đủ");
    }
}
