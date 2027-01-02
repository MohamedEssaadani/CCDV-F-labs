package dev.ccdf.lab03;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The scores of one run. API errors are left out of every score, so each score comes with the
 * number of calls it is based on.
 *
 * @param averageLatency over the calls the API answered, null if it answered none
 * @param cost           estimated USD for the tokens of the answered calls
 */
record Report(
        Run run,
        Score correct,
        Score fraudMisses,
        Score falseAlarms,
        List<String> modelFailures,
        List<String> apiErrors,
        long inputTokens,
        long outputTokens,
        Duration averageLatency,
        BigDecimal cost) {

    /** The tickets that count towards a score, out of how many calls. */
    record Score(List<String> ids, int calls) {

        int count() {
            return ids.size();
        }

        @Override
        public String toString() {
            return count() + "/" + calls;
        }
    }

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    /** @param calls one per ticket, in the same order */
    static Report of(Run run, List<TestTicket> tickets, List<Call> calls, CompareProperties.Price price) {
        List<String> correct = new ArrayList<>();
        List<String> fraudMisses = new ArrayList<>();
        List<String> falseAlarms = new ArrayList<>();
        List<String> modelFailures = new ArrayList<>();
        List<String> apiErrors = new ArrayList<>();
        int scored = 0;
        int fraud = 0;
        int notUrgent = 0;
        long input = 0;
        long output = 0;
        Duration latency = Duration.ZERO;

        for (int i = 0; i < tickets.size(); i++) {
            TestTicket ticket = tickets.get(i);
            Call call = calls.get(i);
            if (call.status() == Call.Status.API_ERROR) {
                apiErrors.add(ticket.id() + " (" + call.detail() + ")");
                continue;
            }
            scored++;
            input += call.inputTokens();
            output += call.outputTokens();
            latency = latency.plus(call.latency());

            Ticket answer = call.answer();
            if (answer == null) {
                modelFailures.add(ticket.id() + " (" + call.detail() + ")");
            } else if (answer.category() == ticket.category()) {
                correct.add(ticket.id());
            }
            // A failed call on a fraud ticket is a miss: nobody was told it is urgent.
            if (ticket.fraud()) {
                fraud++;
                if (answer == null || !answer.urgent()) {
                    fraudMisses.add(ticket.id());
                }
            }
            // Without an answer there can be no alarm, so only answered calls count.
            if (!ticket.urgent() && answer != null) {
                notUrgent++;
                if (answer.urgent()) {
                    falseAlarms.add(ticket.id());
                }
            }
        }

        BigDecimal cost = price.input().multiply(BigDecimal.valueOf(input))
                .add(price.output().multiply(BigDecimal.valueOf(output)))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
        return new Report(
                run,
                new Score(correct, scored),
                new Score(fraudMisses, fraud),
                new Score(falseAlarms, notUrgent),
                modelFailures,
                apiErrors,
                input,
                output,
                scored == 0 ? null : latency.dividedBy(scored),
                cost);
    }

    String format() {
        return """
                %s, effort %s
                  correct category     %s
                  fraud misses         %s %s
                  urgent false alarms  %s %s
                  model failures       %d %s
                  API errors           %d %s
                  tokens               input %d, output %d
                  average latency      %s
                  estimated cost       USD %s""".formatted(
                run.model(), run.effort(),
                correct,
                fraudMisses, fraudMisses.ids(),
                falseAlarms, falseAlarms.ids(),
                modelFailures.size(), modelFailures,
                apiErrors.size(), apiErrors,
                inputTokens, outputTokens,
                averageLatency == null ? "n/a" : averageLatency.toMillis() + " ms",
                cost.toPlainString());
    }
}
