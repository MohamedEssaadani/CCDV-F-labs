package dev.ccdf.lab02;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Map;

/**
 * Answers with server-sent events: any number of "delta" events, then one "done" or "error".
 * The data is JSON, so spaces and newlines in a delta reach the browser unchanged.
 */
@RestController
public class ChatController {

    record ChatRequest(String message) {
    }

    private final ChatService chatService;
    private final Duration sseTimeout;

    public ChatController(ChatService chatService, @Value("${claude.sse-timeout}") Duration sseTimeout) {
        this.chatService = chatService;
        this.sseTimeout = sseTimeout;
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody ChatRequest request) {
        if (request.message() == null || request.message().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message is required");
        }
        SseEmitter emitter = new SseEmitter(sseTimeout.toMillis());
        // The stream blocks, so it runs off the request thread.
        Thread.ofVirtual().start(() -> stream(request.message(), emitter));
        return emitter;
    }

    private void stream(String message, SseEmitter emitter) {
        try {
            // If the browser is gone, send throws, which stops the Claude stream.
            ChatService.Result result =
                    chatService.chat(message, delta -> send(emitter, "delta", Map.of("text", delta)));
            send(emitter, "done", result);
        } catch (RuntimeException e) {
            // ChatService has already logged it. The details are not for the browser.
            try {
                send(emitter, "error", Map.of("message", "The answer could not be completed"));
            } catch (RuntimeException ignored) {
                // Nobody is listening any more.
            }
        }
        emitter.complete();
    }

    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
