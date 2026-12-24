package com.academy.resource;

import com.academy.question.QuestionDtos.FollowUpDto;
import com.academy.question.QuestionDtos.ReferenceDto;

import java.util.List;

/** Parsed, validated question fields ready to persist as a draft. */
public record GeneratedQuestion(
        String title,
        String difficulty,
        String experienceLevel,
        String questionType,
        List<String> tags,
        boolean frequentlyAsked,
        String javaVersion,
        String springVersion,
        String quick,
        String detailed,
        String realWorld,
        String practicalExample,
        String codeExample,
        String commonMistakes,
        String interviewerExpectations,
        List<FollowUpDto> followUps,
        List<ReferenceDto> references
) {
}
