package com.doan.repository;

import com.doan.entity.AttemptAnswer;
import com.doan.entity.Question;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface AttemptAnswerRepository extends JpaRepository<AttemptAnswer, Long> {

    @Modifying
    @Query("delete from AttemptAnswer a where a.question = :q")
    void deleteByQuestion(@Param("q") Question question);

    boolean existsByAttemptStudentAndQuestionAndAttemptStatus(User student, Question question,
                                                             com.doan.entity.ExamAttempt.Status status);

    /** Các câu trắc nghiệm học sinh đã làm sai trong những lượt đã chấm. */
    @Query("select a from AttemptAnswer a join a.attempt t join a.question q " +
           "where t.student = :student and t.status = com.doan.entity.ExamAttempt.Status.GRADED " +
           "and q.questionType <> com.doan.entity.Question.QuestionType.TEXT " +
           "and a.achievedScore < q.score order by t.startTime desc")
    List<AttemptAnswer> findWrongAnswers(@Param("student") User student);
}
