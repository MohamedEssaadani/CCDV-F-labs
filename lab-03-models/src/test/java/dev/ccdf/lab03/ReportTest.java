package dev.ccdf.lab03;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static dev.ccdf.lab03.Ticket.Category.CARD;
import static dev.ccdf.lab03.Ticket.Category.LOAN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReportTest {

    private static final Run RUN = new Run("test-model", "low");
    private static final CompareProperties.Price PRICE =
            new CompareProperties.Price(new BigDecimal("2.00"), new BigDecimal("10.00"));

    @Test
    void scoresOnlyTheCallsTheApiAnswered() {
        List<TestTicket> tickets = List.of(
                ticket("T1", true, true),
                ticket("T2", true, true),
                ticket("T3", true, true),
                ticket("T4", true, true),
                ticket("T5", false, false),
                ticket("T6", false, false),
                ticket("T7", false, false));
        List<Call> calls = List.of(
                answered(CARD, true, 100),
                answered(LOAN, false, 300),
                failed(Call.Status.MODEL_FAILURE, "stop_reason refusal", 200),
                failed(Call.Status.API_ERROR, "RateLimitException", 9000),
                answered(CARD, true, 200),
                answered(CARD, false, 200),
                failed(Call.Status.MODEL_FAILURE, "unreadable output", 200));

        Report report = Report.of(RUN, tickets, calls, PRICE);

        assertEquals("3/6", report.correct().toString());
        assertEquals("2/3", report.fraudMisses().toString());
        assertEquals(List.of("T2", "T3"), report.fraudMisses().ids());
        assertEquals("1/2", report.falseAlarms().toString());
        assertEquals(List.of("T5"), report.falseAlarms().ids());
        assertEquals(List.of("T3 (stop_reason refusal)", "T7 (unreadable output)"), report.modelFailures());
        assertEquals(List.of("T4 (RateLimitException)"), report.apiErrors());
        assertEquals(6000, report.inputTokens());
        assertEquals(600, report.outputTokens());
        assertEquals(Duration.ofMillis(200), report.averageLatency());
        // 6000 x 2 / 1e6 + 600 x 10 / 1e6
        assertEquals(new BigDecimal("0.018000"), report.cost());
    }

    @Test
    void hasNoLatencyWhenEveryCallHitAnApiError() {
        Report report = Report.of(RUN, List.of(ticket("T1", true, true)),
                List.of(failed(Call.Status.API_ERROR, "AnthropicIoException", 50)), PRICE);

        assertEquals("0/0", report.correct().toString());
        assertNull(report.averageLatency());
        assertEquals(new BigDecimal("0.000000"), report.cost());
    }

    private static TestTicket ticket(String id, boolean urgent, boolean fraud) {
        return new TestTicket(id, "text", CARD, urgent, fraud, false);
    }

    private static Call answered(Ticket.Category category, boolean urgent, long millis) {
        return new Call(Call.Status.OK, new Ticket(category, urgent), null,
                1000, 100, Duration.ofMillis(millis));
    }

    private static Call failed(Call.Status status, String detail, long millis) {
        long tokens = status == Call.Status.API_ERROR ? 0 : 1;
        return new Call(status, null, detail, 1000 * tokens, 100 * tokens, Duration.ofMillis(millis));
    }
}
