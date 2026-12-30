package dev.ccdf.lab02;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. */
@ExtendWith(OutputCaptureExtension.class)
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
                List.of(MessageParam.ofUserOfContentBlockParams(List.of(block("Hi"))),
                        MessageParam.ofAssistantOfContentBlockParams(List.of(block("Hello")))),
                service.history());
    }

    @Test
    void marksOnlyTheSystemPromptWhenTheHistoryIsEmpty() {
        completeTurn("Hi", "Hello");

        MessageCreateParams request = requests(1).getFirst();
        assertSystemMarked(request);
        assertEquals(List.of("Hi"), texts(request));
        assertEquals(List.of(false), marks(request));
    }

    @Test
    void marksTheEndOfTheHistoryButNotTheNewQuestion() {
        completeTurn("Q1", "A1");
        completeTurn("Q2", "A2");

        MessageCreateParams request = requests(2).getLast();
        assertSystemMarked(request);
        assertEquals(List.of("Q1", "A1", "Q2"), texts(request));
        assertEquals(List.of(false, true, false), marks(request));
    }

    @Test
    void movesTheHistoryBreakpointToTheNewestAnswer() {
        completeTurn("Q1", "A1");
        completeTurn("Q2", "A2");
        completeTurn("Q3", "A3");

        MessageCreateParams request = requests(3).getLast();
        assertSystemMarked(request);
        assertEquals(List.of("Q1", "A1", "Q2", "A2", "Q3"), texts(request));
        assertEquals(List.of(false, false, false, true, false), marks(request));
        // The stored history itself has no markers.
        assertTrue(service.history().stream()
                .allMatch(message -> onlyBlock(message).cacheControl().isEmpty()));
    }

    @Test
    void keepsTheHistoryBreakpointInPlaceAfterAFailedTurn() {
        completeTurn("Q1", "A1");
        streamReturns(Stream.of(text("lost")));
        assertThrows(IllegalStateException.class, () -> service.chat("Q2", deltas::add));
        completeTurn("Q3", "A3");

        MessageCreateParams request = requests(3).getLast();
        assertEquals(List.of("Q1", "A1", "Q3"), texts(request));
        assertEquals(List.of(false, true, false), marks(request));
    }

    @Test
    void logsCacheUsageFromMessageStartEvenWhenTheStreamThenBreaks(CapturedOutput output) {
        streamReturns(Stream.of(event("""
                {"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant",
                 "model":"test-model","content":[],"stop_reason":null,"stop_sequence":null,
                 "usage":{"input_tokens":7,"cache_creation_input_tokens":20,
                          "cache_read_input_tokens":900,"output_tokens":1}}}
                """)));

        assertThrows(IllegalStateException.class, () -> service.chat("Hi", deltas::add));

        assertTrue(output.getOut().contains(
                "cache_creation_input_tokens=20 cache_read_input_tokens=900 input_tokens=7"));
    }

    private void completeTurn(String question, String answer) {
        streamReturns(Stream.of(text(answer), stopReason("end_turn"), messageStop()));
        service.chat(question, deltas::add);
    }

    private List<MessageCreateParams> requests(int count) {
        ArgumentCaptor<MessageCreateParams> captor = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messages, times(count)).createStreaming(captor.capture());
        return captor.getAllValues();
    }

    private static void assertSystemMarked(MessageCreateParams request) {
        List<TextBlockParam> system = request.system().orElseThrow().asTextBlockParams();
        assertEquals(1, system.size());
        assertEquals("Be brief.", system.getFirst().text());
        assertTrue(system.getFirst().cacheControl().isPresent());
    }

    private static TextBlockParam onlyBlock(MessageParam message) {
        List<ContentBlockParam> blocks = message.content().asContentBlockParams();
        assertEquals(1, blocks.size());
        return blocks.getFirst().asText();
    }

    private static List<String> texts(MessageCreateParams request) {
        return request.messages().stream().map(message -> onlyBlock(message).text()).toList();
    }

    private static List<Boolean> marks(MessageCreateParams request) {
        return request.messages().stream()
                .map(message -> onlyBlock(message).cacheControl().isPresent())
                .toList();
    }

    private static ContentBlockParam block(String text) {
        return ContentBlockParam.ofText(TextBlockParam.builder().text(text).build());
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
