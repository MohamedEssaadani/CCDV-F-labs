package dev.ccdf.lab06;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. The responses are real SDK objects. */
class TicketServiceTest {

    private final MessageService messages = mock(MessageService.class);
    private TicketService service;

    @BeforeEach
    void setUp() throws IOException {
        AnthropicClient client = mock(AnthropicClient.class);
        when(client.messages()).thenReturn(messages);
        service = new TicketService(client, "test-model",
                new ByteArrayResource("version: test-v1\n\nClassify.".getBytes()), 100);
    }

    @Test
    void needsReviewWhenTheAnswerIsCutOff() {
        respondWith("max_tokens", """
                [{"type":"text","text":"{\\"category\\":\\"CA"}]
                """);

        assertEquals(TicketService.Result.needsReview("max_tokens"), service.classify("My card"));
    }

    @Test
    void needsReviewWhenTheModelRefuses() {
        respondWith("refusal", "[]");

        assertEquals(TicketService.Result.needsReview("refusal"), service.classify("My card"));
    }

    @Test
    void returnsTheTicketAfterEndTurn() {
        respondWith("end_turn", """
                [{"type":"thinking","thinking":"","signature":"sig"},
                 {"type":"text","text":"{\\"category\\":\\"CARD\\",\\"urgent\\":true}"}]
                """);

        assertEquals(TicketService.Result.ok(new Ticket(Ticket.Category.CARD, true)),
                service.classify("Someone is using my card"));
    }

    @Test
    void needsReviewWhenTheJsonDoesNotParse() {
        respondWith("end_turn", """
                [{"type":"text","text":"not json"}]
                """);

        assertEquals(TicketService.Result.needsReview("invalid output"), service.classify("My card"));
    }

    private void respondWith(String stopReason, String content) {
        when(messages.create(ArgumentMatchers.<StructuredMessageCreateParams<Ticket>>any()))
                .thenReturn(new StructuredMessage<>(Ticket.class, Responses.message(stopReason, content)));
    }
}
