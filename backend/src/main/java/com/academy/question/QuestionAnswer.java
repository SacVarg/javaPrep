package com.academy.question;

import com.academy.common.enums.AnswerFormat;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "question_answers")
@Getter
@Setter
@NoArgsConstructor
public class QuestionAnswer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer_format", nullable = false, length = 20)
    private AnswerFormat answerFormat;

    @Column(nullable = false, columnDefinition = "text")
    private String content;
}
