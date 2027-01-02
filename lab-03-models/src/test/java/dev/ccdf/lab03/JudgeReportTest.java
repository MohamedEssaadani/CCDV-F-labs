package dev.ccdf.lab03;

import org.junit.jupiter.api.Test;

import java.util.List;

import static dev.ccdf.lab03.Verdict.Result.FAIL;
import static dev.ccdf.lab03.Verdict.Result.PASS;
import static org.junit.jupiter.api.Assertions.assertEquals;

class JudgeReportTest {

    @Test
    void comparesEachCriterionAndKeepsApiErrorsApart() {
        List<CalibrationPair> pairs = List.of(
                pair("C1", "pass", "fail", "pass"),
                pair("C2", "fail", "pass", "pass"),
                pair("C3", "pass", "pass", "pass"),
                pair("C4", "fail", "fail", "fail"));
        List<JudgeCall> calls = List.of(
                verdict(PASS, PASS, PASS),
                verdict(FAIL, FAIL, PASS),
                new JudgeCall(Call.Status.MODEL_FAILURE, null, "stop_reason refusal"),
                new JudgeCall(Call.Status.API_ERROR, null, "RateLimitException"));

        JudgeReport report = JudgeReport.of(pairs, calls);

        assertEquals(List.of(
                new JudgeReport.Score(JudgeReport.Criterion.KEEPS_KEY_FACTS, 2, 3, 0, 1, 0, 1),
                new JudgeReport.Score(JudgeReport.Criterion.INVENTS_NOTHING, 0, 3, 1, 1, 1, 1),
                new JudgeReport.Score(JudgeReport.Criterion.SHOWS_URGENCY, 2, 3, 0, 0, 0, 2)),
                report.scores());
        assertEquals(List.of(
                "C3, keeps key facts: human pass, judge gave no verdict (stop_reason refusal)",
                "C1, invents nothing: human fail, judge pass. Judge's reason: why",
                "C2, invents nothing: human pass, judge fail. Judge's reason: why",
                "C3, invents nothing: human pass, judge gave no verdict (stop_reason refusal)",
                "C3, shows urgency: human pass, judge gave no verdict (stop_reason refusal)"),
                report.disagreements());
        assertEquals(List.of("C4 (RateLimitException)"), report.apiErrors());
    }

    private static CalibrationPair pair(String id, String facts, String invents, String urgency) {
        return new CalibrationPair(id, "T01", "complaint", "summary",
                new CalibrationPair.HumanVerdict(facts, invents, urgency));
    }

    private static JudgeCall verdict(Verdict.Result facts, Verdict.Result invents, Verdict.Result urgency) {
        return new JudgeCall(Call.Status.OK, new Verdict(
                new Verdict.Criterion("why", facts),
                new Verdict.Criterion("why", invents),
                new Verdict.Criterion("why", urgency)), null);
    }
}
