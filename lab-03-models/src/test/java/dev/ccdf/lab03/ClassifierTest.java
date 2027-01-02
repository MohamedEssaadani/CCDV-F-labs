package dev.ccdf.lab03;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.errors.UnexpectedStatusCodeException;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. The responses are real SDK objects. */
class ClassifierTest {

    private static final Run RUN = new Run("test-model", "low");

    private final MessageService messages = mock(MessageService.class);
    private Classifier classifier;

    @BeforeEach
    void setUp() throws IOException {
        AnthropicClient client = mock(AnthropicClient.class);
        when(client.messages()).thenReturn(messages);
        classifier = new Classifier(client,
                new ByteArrayResource("version: test-v1\n\nClassify.".getBytes()), 100);
    }

    @Test
    void sendsTheModelAndEffortOfTheRun() {
        respondWith("end_turn", """
                [{"type":"text","text":"{\\"category\\":\\"CARD\\",\\"urgent\\":true}"}]
                """);

        classifier.classify(RUN, "My card");

        ArgumentCaptor<StructuredMessageCreateParams<Ticket>> params = ArgumentCaptor.captor();
        verify(messages).create(params.capture());
        assertEquals("test-model", params.getValue().rawParams().model().asString());
        assertEquals(OutputConfig.Effort.LOW,
                params.getValue().rawParams().outputConfig().orElseThrow().effort().orElseThrow());
    }

    @Test
    void returnsTheAnswerWithItsTokens() {
        respondWith("end_turn", """
                [{"type":"thinking","thinking":"","signature":"sig"},
                 {"type":"text","text":"{\\"category\\":\\"CARD\\",\\"urgent\\":true}"}]
                """);

        Call call = classifier.classify(RUN, "My card");

        assertEquals(Call.Status.OK, call.status());
        assertEquals(new Ticket(Ticket.Category.CARD, true), call.answer());
        assertEquals(10, call.inputTokens());
        assertEquals(5, call.outputTokens());
    }

    @Test
    void anUnexpectedStopReasonIsAModelFailureThatKeepsItsTokens() {
        respondWith("max_tokens", """
                [{"type":"text","text":"{\\"category\\":\\"CA"}]
                """);

        Call call = classifier.classify(RUN, "My card");

        assertEquals(Call.Status.MODEL_FAILURE, call.status());
        assertEquals("stop_reason max_tokens", call.detail());
        assertNull(call.answer());
        assertEquals(5, call.outputTokens());
    }

    @Test
    void unreadableOutputIsAModelFailure() {
        for (String content : new String[] {
                "[]",
                "[{\"type\":\"text\",\"text\":\"not json\"}]",
                "[{\"type\":\"text\",\"text\":\"{}\"}]",
                "[{\"type\":\"text\",\"text\":\"{\\\"category\\\":\\\"PIZZA\\\",\\\"urgent\\\":true}\"}]"}) {
            respondWith("end_turn", content);

            Call call = classifier.classify(RUN, "My card");

            assertEquals(Call.Status.MODEL_FAILURE, call.status(), content);
            assertEquals("unreadable output", call.detail(), content);
        }
    }

    @Test
    void rateLimitServerAndNetworkErrorsAreApiErrors() {
        for (RuntimeException error : new RuntimeException[] {
                RateLimitException.builder().headers(Headers.builder().build())
                        .body(JsonValue.from("slow down")).build(),
                UnexpectedStatusCodeException.builder().statusCode(529).headers(Headers.builder().build())
                        .body(JsonValue.from("overloaded")).build(),
                new AnthropicIoException("connection reset")}) {
            failWith(error);

            Call call = classifier.classify(RUN, "My card");

            assertEquals(Call.Status.API_ERROR, call.status(), error.toString());
            assertEquals(0, call.inputTokens());
        }
    }

    @Test
    void aBadKeyStopsTheRun() {
        failWith(UnauthorizedException.builder().headers(Headers.builder().build())
                .body(JsonValue.from("bad key")).build());

        assertThrows(UnauthorizedException.class, () -> classifier.classify(RUN, "My card"));
    }

    private void respondWith(String stopReason, String content) {
        when(messages.create(ArgumentMatchers.<StructuredMessageCreateParams<Ticket>>any()))
                .thenReturn(new StructuredMessage<>(Ticket.class, Responses.message(stopReason, content)));
    }

    private void failWith(RuntimeException error) {
        // doThrow, because the loop replaces a stub that already throws.
        doThrow(error).when(messages)
                .create(ArgumentMatchers.<StructuredMessageCreateParams<Ticket>>any());
    }
}
