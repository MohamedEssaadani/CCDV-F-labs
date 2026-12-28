package dev.ccdf.lab02;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. */
class ChatServiceTest {

    private final MessageService messages = mock(MessageService.class);
    private final List<String> deltas = new ArrayList<>();
    private StreamResponse<RawMessageStreamEvent> response;
    private ChatService service;

    @BeforeEach
    void setUp() throws IOException {
        AnthropicClient client = mock(AnthropicClient.class);
        when(client.messages()).thenReturn(messages);
        service = new ChatService(client, "test-model",
                new ByteArrayResource("version: test-v1\n\nBe brief.".getBytes()), 100);
    }

    @Test
    void savesNothingWhenTheStreamBreaksHalfway() {
        streamReturns(Stream.concat(
                Stream.of(text("Hel"), text("lo")),
                Stream.generate(() -> {
                    throw new AnthropicIoException("connection reset");
                })));

        assertThrows(AnthropicIoException.class, () -> service.chat("Hi", deltas::add));

        assertEquals(List.of("Hel", "lo"), deltas);
        assertTrue(service.history().isEmpty());
        verify(response).close();
    }

    @Test
    void savesNothingWhenTheStreamEndsWithoutMessageStop() {
        streamReturns(Stream.of(text("Hel"), stopReason("end_turn")));

        assertThrows(IllegalStateException.class, () -> service.chat("Hi", deltas::add));

        assertTrue(service.history().isEmpty());
    }

    @Test
    void savesNothingWhenTheAnswerIsCutOff() {
        streamReturns(Stream.of(text("Hel"), stopReason("max_tokens"), messageStop()));

        ChatService.Result result = service.chat("Hi", deltas::add);

        assertEquals(new ChatService.Result("max_tokens", false), result);
        assertTrue(service.history().isEmpty());
    }

    @Test
    void savesQuestionAndAnswerAfterEndTurn() {
        streamReturns(Stream.of(text("Hel"), text("lo"), stopReason("end_turn"), messageStop()));

        ChatService.Result result = service.chat("Hi", deltas::add);

        assertEquals(new ChatService.Result("end_turn", true), result);
        assertEquals(List.of("Hel", "lo"), deltas);
        assertEquals(
                List.of(MessageParam.ofUser("Hi"),
                        MessageParam.ofAssistant("Hello")),
                service.history());
    }

    @SuppressWarnings("unchecked")
    private void streamReturns(Stream<RawMessageStreamEvent> events) {
        response = mock(StreamResponse.class);
        when(response.stream()).thenReturn(events);
        when(messages.createStreaming(any(MessageCreateParams.class))).thenReturn(response);
    }

    private static RawMessageStreamEvent text(String text) {
        return event("""
                {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"%s"}}
                """.formatted(text));
    }

    private static RawMessageStreamEvent stopReason(String reason) {
        return event("""
                {"type":"message_delta","delta":{"stop_reason":"%s"},"usage":{"output_tokens":2}}
                """.formatted(reason));
    }

    private static RawMessageStreamEvent messageStop() {
        return event("""
                {"type":"message_stop"}
                """);
    }

    private static RawMessageStreamEvent event(String json) {
        try {
            return ObjectMappers.jsonMapper().readValue(json, RawMessageStreamEvent.class);
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
    }
}
