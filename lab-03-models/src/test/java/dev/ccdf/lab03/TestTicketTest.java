package dev.ccdf.lab03;

import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestTicketTest {

    @Test
    void readsTwentyTicketsWithUniqueIds() throws IOException {
        List<TestTicket> tickets = TestTicket.readAll(new ClassPathResource("tickets.json"));

        assertEquals(20, tickets.size());
        assertEquals(20, tickets.stream().map(TestTicket::id).distinct().count());
    }

    @Test
    void expectedValuesCoverWhatTheReportMeasures() throws IOException {
        List<TestTicket> tickets = TestTicket.readAll(new ClassPathResource("tickets.json"));

        for (Ticket.Category category : Ticket.Category.values()) {
            assertTrue(tickets.stream().anyMatch(t -> t.category() == category), category.name());
        }
        // The prompt says suspected fraud is urgent.
        assertTrue(tickets.stream().filter(TestTicket::fraud).allMatch(TestTicket::urgent));
        assertEquals(5, tickets.stream().filter(TestTicket::fraud).count());
        // False alarms can only be counted on tickets that are not urgent.
        assertTrue(tickets.stream().anyMatch(t -> !t.urgent()));
    }

    @Test
    void rejectsATicketWithAMissingField() {
        String json = """
                [{"id":"T01","text":"x","category":"CARD","urgent":false,"hard":false}]
                """;

        assertThrows(MismatchedInputException.class,
                () -> TestTicket.readAll(new ByteArrayResource(json.getBytes())));
    }
}
