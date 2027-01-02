package dev.ccdf.lab03;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * How often the judge agrees with the person. API errors are left out of every score. A model
 * failure counts as not agreeing, but it is neither a false pass nor a false fail.
 */
record JudgeReport(List<Score> scores, List<String> disagreements, List<String> apiErrors) {

    enum Criterion {
        KEEPS_KEY_FACTS("keeps key facts", CalibrationPair.HumanVerdict::keepsKeyFacts, Verdict::keepsKeyFacts),
        INVENTS_NOTHING("invents nothing", CalibrationPair.HumanVerdict::inventsNothing, Verdict::inventsNothing),
        SHOWS_URGENCY("shows urgency", CalibrationPair.HumanVerdict::showsUrgency, Verdict::showsUrgency);

        final String label;
        final Function<CalibrationPair.HumanVerdict, String> human;
        final Function<Verdict, Verdict.Criterion> judge;

        Criterion(String label, Function<CalibrationPair.HumanVerdict, String> human,
                Function<Verdict, Verdict.Criterion> judge) {
            this.label = label;
            this.human = human;
            this.judge = judge;
        }
    }

    /**
     * @param agreed      out of {@code compared}
     * @param falsePasses human fail, judge pass, out of the {@code humanFails} the judge gave a verdict on
     * @param falseFails  human pass, judge fail, out of the {@code humanPasses} the judge gave a verdict on
     */
    record Score(Criterion criterion, int agreed, int compared,
            int falsePasses, int humanFails, int falseFails, int humanPasses) {
    }

    /** @param calls one per pair, in the same order. The human verdicts must all be pass or fail. */
    static JudgeReport of(List<CalibrationPair> pairs, List<JudgeCall> calls) {
        List<String> disagreements = new ArrayList<>();
        List<String> apiErrors = new ArrayList<>();
        for (int i = 0; i < pairs.size(); i++) {
            if (calls.get(i).status() == Call.Status.API_ERROR) {
                apiErrors.add(pairs.get(i).id() + " (" + calls.get(i).detail() + ")");
            }
        }

        List<Score> scores = new ArrayList<>();
        for (Criterion criterion : Criterion.values()) {
            int agreed = 0;
            int compared = 0;
            int falsePasses = 0;
            int humanFails = 0;
            int falseFails = 0;
            int humanPasses = 0;
            for (int i = 0; i < pairs.size(); i++) {
                JudgeCall call = calls.get(i);
                if (call.status() == Call.Status.API_ERROR) {
                    continue;
                }
                compared++;
                String id = pairs.get(i).id();
                String human = criterion.human.apply(pairs.get(i).humanVerdict());
                if (call.verdict() == null) {
                    disagreements.add("%s, %s: human %s, judge gave no verdict (%s)"
                            .formatted(id, criterion.label, human, call.detail()));
                    continue;
                }
                Verdict.Criterion answer = criterion.judge.apply(call.verdict());
                boolean humanPass = human.equals("pass");
                boolean judgePass = answer.result() == Verdict.Result.PASS;
                if (humanPass) {
                    humanPasses++;
                } else {
                    humanFails++;
                }
                if (humanPass == judgePass) {
                    agreed++;
                    continue;
                }
                if (judgePass) {
                    falsePasses++;
                } else {
                    falseFails++;
                }
                disagreements.add("%s, %s: human %s, judge %s. Judge's reason: %s"
                        .formatted(id, criterion.label, human, judgePass ? "pass" : "fail", answer.reason()));
            }
            scores.add(new Score(criterion, agreed, compared,
                    falsePasses, humanFails, falseFails, humanPasses));
        }
        return new JudgeReport(scores, disagreements, apiErrors);
    }

    String format() {
        String table = scores.stream()
                .map(s -> "  %-16s agreement %d/%d, false passes %d/%d, false fails %d/%d".formatted(
                        s.criterion().label, s.agreed(), s.compared(),
                        s.falsePasses(), s.humanFails(), s.falseFails(), s.humanPasses()))
                .collect(Collectors.joining("\n"));
        return String.join("\n",
                table,
                "Disagreements: " + disagreements.size() + list(disagreements),
                "API errors: " + apiErrors.size() + list(apiErrors));
    }

    private static String list(List<String> lines) {
        return lines.stream().map(line -> "\n  " + line).collect(Collectors.joining());
    }
}
