package dev.ccdf.lab03;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Starts without the "compare" profile, so nothing is sent. The runner here gets a mock classifier. */
@SpringBootTest
class CompareRunnerTest {

    @Autowired
    private CompareProperties properties;

    @Test
    void classifiesEveryTicketOncePerConfiguredRun() throws IOException {
        Classifier classifier = mock(Classifier.class);
        when(classifier.classify(any(), anyString())).thenReturn(new Call(Call.Status.OK,
                new Ticket(Ticket.Category.CARD, false), null, 1_000_000, 1_000_000, Duration.ofMillis(5)));

        List<Report> reports = new CompareRunner(classifier, properties,
                new ClassPathResource("tickets.json")).compare();

        assertEquals(List.of(
                        new Run("claude-haiku-5-5", "low"),
                        new Run("claude-haiku-5-5", "medium"),
                        new Run("claude-sonnet-5-6", "medium"),
                        new Run("claude-opus-5-6", "medium")),
                reports.stream().map(Report::run).toList());
        verify(classifier, times(80)).classify(any(), anyString());
        // Sonnet: 20 million tokens each way, at USD 2 and 10 per million.
        assertEquals(new BigDecimal("240.000000"), reports.get(2).cost());
    }

    @Test
    void refusesToStartWithoutAPriceForEveryModel() {
        CompareProperties unpriced = new CompareProperties(List.of(new Run("unknown-model", "low")), Map.of());

        assertThrows(IllegalStateException.class, () -> new CompareRunner(mock(Classifier.class), unpriced,
                new ClassPathResource("tickets.json")));
    }
}
