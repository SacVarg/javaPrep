package com.academy.question;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Objects;

@Entity
@Table(name = "question_relations")
@IdClass(QuestionRelation.QuestionRelationId.class)
@Getter
@Setter
@NoArgsConstructor
public class QuestionRelation {

    @Id
    @jakarta.persistence.Column(name = "question_id")
    private Long questionId;

    @Id
    @jakarta.persistence.Column(name = "related_question_id")
    private Long relatedQuestionId;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class QuestionRelationId implements Serializable {
        private Long questionId;
        private Long relatedQuestionId;

        public QuestionRelationId(Long questionId, Long relatedQuestionId) {
            this.questionId = questionId;
            this.relatedQuestionId = relatedQuestionId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof QuestionRelationId that)) return false;
            return Objects.equals(questionId, that.questionId) && Objects.equals(relatedQuestionId, that.relatedQuestionId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(questionId, relatedQuestionId);
        }
    }
}
