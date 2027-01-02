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

/** Runs the comparison. Calls the real API, so it needs the "compare" profile. */
@Component
@Profile("compare")
class CompareRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(CompareRunner.class);

    private final Classifier classifier;
    private final CompareProperties properties;
    private final List<TestTicket> tickets;

    CompareRunner(
            Classifier classifier,
            CompareProperties properties,
            @Value("${claude.tickets-file}") Resource ticketsFile) throws IOException {
        // Checked now, so that a missing price does not show up after the calls are paid for.
        for (Run run : properties.runs()) {
            if (!properties.prices().containsKey(run.model())) {
                throw new IllegalStateException("No price under claude.prices for " + run.model());
            }
        }
        this.classifier = classifier;
        this.properties = properties;
        this.tickets = TestTicket.readAll(ticketsFile);
    }

    @Override
    public void run(String... args) {
        compare();
    }

    /** One call at a time, so the latencies can be compared. Each report is logged as its run ends. */
    List<Report> compare() {
        List<Report> reports = new ArrayList<>();
        for (Run run : properties.runs()) {
            log.info("Classifying {} tickets: model={} effort={} prompt={}",
                    tickets.size(), run.model(), run.effort(), classifier.promptVersion());
            List<Call> calls = tickets.stream()
                    .map(ticket -> classifier.classify(run, ticket.text()))
                    .toList();
            Report report = Report.of(run, tickets, calls, properties.prices().get(run.model()));
            log.info("Result:\n{}", report.format());
            reports.add(report);
        }
        return reports;
    }
}
