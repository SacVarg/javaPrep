package com.academy.interview;

import com.academy.question.Question;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RuleBasedEvaluatorTest {

    private final RuleBasedEvaluator evaluator = new RuleBasedEvaluator();

    private Question question() {
        Question q = new Question();
        q.setTitle("volatile vs synchronized: what guarantees does each provide?");
        return q;
    }

    private static final String QUICK =
            "volatile provides visibility and ordering but not atomicity; synchronized provides mutual "
                    + "exclusion, visibility and atomicity for a block or method.";
    private static final String DETAILED =
            "volatile writes go to main memory and reads force a refresh, establishing happens-before. "
                    + "Synchronized uses a monitor lock, so only one thread enters at a time.";

    @Test
    void emptyAnswerScoresZeroAndIsExplicitlyRuleBased() {
        var result = evaluator.evaluate(question(), QUICK, DETAILED, "   ");

        assertEquals(0.0, result.overallScore());
        assertEquals(0.0, result.technicalAccuracy());
        assertTrue(result.feedback().startsWith("Rule-based evaluation"));
        assertTrue(result.feedback().contains("no answer"));
        assertFalse(result.missingConcepts().isEmpty());
        assertTrue(result.modelAnswer().contains("Quick answer"));
    }

    @Test
    void strongStructuredAnswerScoresHigherThanWeakShortAnswer() {
        String strong = """
                volatile guarantees visibility and ordering for a single variable, because writes are flushed
                and reads see the latest value, but it does not provide atomicity for compound operations.
                synchronized provides mutual exclusion, visibility and atomicity using a monitor lock, so one
                thread enters at a time. In production, I used volatile for a shutdown flag and synchronized
                (or a lock) for counters; metrics and load tests showed the counter race was fixed. However,
                synchronized blocks can hurt latency if held during slow I/O, so keep the critical section small.
                """;
        var strongResult = evaluator.evaluate(question(), QUICK, DETAILED, strong);
        var weakResult = evaluator.evaluate(question(), QUICK, DETAILED, "volatile is fast.");

        assertTrue(strongResult.overallScore() > weakResult.overallScore(),
                "expected strong=" + strongResult.overallScore() + " > weak=" + weakResult.overallScore());
        assertTrue(strongResult.feedback().startsWith("Rule-based evaluation (heuristic, not AI)"));
        assertTrue(strongResult.feedback().contains("Good answer length"));
        assertTrue(weakResult.feedback().contains("short"));
    }

    @Test
    void scoresStayWithinZeroToHundred() {
        String huge = (QUICK + " " + DETAILED + " production metric log alert cache thread heap. ").repeat(40);
        var result = evaluator.evaluate(question(), QUICK, DETAILED, huge);

        for (double score : new double[]{result.technicalAccuracy(), result.depth(), result.practicalExperience(),
                result.problemSolving(), result.communication(), result.overallScore()}) {
            assertTrue(score >= 0.0 && score <= 100.0, "score out of range: " + score);
        }
        assertTrue(result.missingConcepts().size() <= 6);
    }

    @Test
    void missingConceptsAreReportedForOffTopicAnswer() {
        String offTopic = "I enjoy hiking on weekends and drinking coffee with my friends in the mountains.";
        var result = evaluator.evaluate(question(), QUICK, DETAILED, offTopic);

        assertFalse(result.missingConcepts().isEmpty());
        assertTrue(result.feedback().contains("Concepts to add"));
        assertTrue(result.technicalAccuracy() < 60.0);
    }
}
