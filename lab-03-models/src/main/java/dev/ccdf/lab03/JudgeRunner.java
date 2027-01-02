package dev.ccdf.lab03;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Runs the judge on the calibration set. Calls the real API, so it needs the "judge" profile. */
@Component
@Profile("judge")
class JudgeRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(JudgeRunner.class);

    private final Judge judge;
    private final List<CalibrationPair> pairs;

    JudgeRunner(Judge judge, @Value("${claude.judge.calibration-file}") Resource calibrationFile)
            throws IOException {
        this.judge = judge;
        this.pairs = CalibrationPair.readAll(calibrationFile);
        // Checked now, so that no call is paid for when there is nothing to compare it with.
        List<String> problems = problems(pairs);
        if (!problems.isEmpty()) {
            throw new IllegalStateException(
                    "Each human_verdict must be \"pass\" or \"fail\". Fix: " + String.join(", ", problems));
        }
    }

    @Override
    public void run(String... args) {
        evaluate();
    }

    JudgeReport evaluate() {
        log.info("Judging {} summaries: model={} prompt={}",
                pairs.size(), judge.model(), judge.promptVersion());
        JudgeReport report = JudgeReport.of(pairs, pairs.stream()
                .map(pair -> judge.judge(pair.complaint(), pair.summary()))
                .toList());
        log.info("Result:\n{}", report.format());
        return report;
    }

    private static List<String> problems(List<CalibrationPair> pairs) {
        List<String> problems = new ArrayList<>();
        for (CalibrationPair pair : pairs) {
            for (JudgeReport.Criterion criterion : JudgeReport.Criterion.values()) {
                String value = criterion.human.apply(pair.humanVerdict());
                if (!value.equals("pass") && !value.equals("fail")) {
                    problems.add(pair.id() + " " + criterion.label + " is \"" + value + "\"");
                }
            }
        }
        return problems;
    }
}
