package dev.ccdf.lab02;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Usage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/** Holds a single conversation. Turns run one at a time. */
@Service
public class ChatService {

    /** How a stream that reached message_stop ended. */
    public record Result(String stopReason, boolean saved) {
    }

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final String VERSION_PREFIX = "version:";
    private static final CacheControlEphemeral BREAKPOINT = CacheControlEphemeral.builder().build();

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;
    private final String systemPrompt;
    private final String promptVersion;
    private final List<MessageParam> history = new ArrayList<>();
    private final ReentrantLock turnLock = new ReentrantLock();

    public ChatService(
            AnthropicClient client,
            @Value("${claude.model}") String model,
            @Value("${claude.prompt-file}") Resource promptFile,
            @Value("${claude.max-tokens}") long maxTokens) throws IOException {
        this.client = client;
        this.model = model;
        this.maxTokens = maxTokens;

        String prompt = promptFile.getContentAsString(StandardCharsets.UTF_8);
        String firstLine = prompt.lines().findFirst().orElse("");
        if (!firstLine.startsWith(VERSION_PREFIX)) {
            throw new IllegalStateException("Prompt file must start with a 'version:' line: " + promptFile);
        }
        this.promptVersion = firstLine.substring(VERSION_PREFIX.length()).strip();
        // The version line is for our logs, so it is not sent to the model.
        this.systemPrompt = prompt.substring(firstLine.length()).strip();
    }

    /**
     * Streams one answer, passing each text delta to {@code onDelta}. The question and the answer
     * are saved to the history only if the stream reaches message_stop with stop_reason end_turn.
     *
     * @throws RuntimeException if the stream fails, ends early, or {@code onDelta} throws
     */
    public Result chat(String userText, Consumer<String> onDelta) {
        turnLock.lock();
        try {
            return streamTurn(userText, onDelta);
        } catch (RuntimeException e) {
            log.warn("Stream failed, nothing saved to the history", e);
            throw e;
        } finally {
            turnLock.unlock();
        }
    }

    List<MessageParam> history() {
        return List.copyOf(history);
    }

    private Result streamTurn(String userText, Consumer<String> onDelta) {
        // Caching matches the request prefix, in the order system then messages. There are two
        // breakpoints: the system prompt, and the end of the saved history. The new question gets
        // none. The breakpoint is put on a copy, so the stored history never collects markers.
        List<MessageParam> messages = new ArrayList<>(history);
        if (!messages.isEmpty()) {
            // The history always ends with an answer, which is a single text block.
            TextBlockParam answerBlock = messages.getLast().content().asContentBlockParams().getLast().asText();
            messages.set(messages.size() - 1,
                    assistantMessage(answerBlock.toBuilder().cacheControl(BREAKPOINT).build()));
        }
        MessageParam question = MessageParam.ofUserOfContentBlockParams(
                List.of(ContentBlockParam.ofText(textBlock(userText))));
        // The new question is only in the request for now, not in the history.
        messages.add(question);

        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                        .text(systemPrompt)
                        .cacheControl(BREAKPOINT)
                        .build()))
                .messages(messages)
                .build();

        StringBuilder answer = new StringBuilder();
        StopReason stopReason = null;
        boolean stopped = false;

        // Closing the stream also ends the HTTP call if we leave early.
        try (StreamResponse<RawMessageStreamEvent> response = client.messages().createStreaming(params)) {
            Iterator<RawMessageStreamEvent> events = response.stream().iterator();
            while (events.hasNext()) {
                RawMessageStreamEvent event = events.next();

                // Logged as soon as it arrives, so a turn that fails later still shows it.
                event.messageStart().ifPresent(start -> logUsage(start.message().usage()));
                event.contentBlockDelta()
                        .flatMap(block -> block.delta().text())
                        .ifPresent(delta -> {
                            answer.append(delta.text());
                            onDelta.accept(delta.text());
                        });
                if (event.messageDelta().isPresent()) {
                    stopReason = event.messageDelta().get().delta().stopReason().orElse(null);
                }
                if (event.messageStop().isPresent()) {
                    stopped = true;
                }
            }
        }

        // A dropped connection can also end the stream without any exception.
        if (!stopped) {
            throw new IllegalStateException("The stream ended before message_stop");
        }

        String reason = stopReason == null ? "none" : stopReason.asString();
        boolean saved = StopReason.END_TURN.equals(stopReason);
        if (saved) {
            history.add(question);
            history.add(assistantMessage(textBlock(answer.toString())));
            log.info("model={} prompt={} stop_reason={}", model, promptVersion, reason);
        } else {
            log.warn("Nothing saved to the history: model={} prompt={} stop_reason={}",
                    model, promptVersion, reason);
        }
        return new Result(reason, saved);
    }

    // input_tokens counts only what comes after the last breakpoint, not what was cached.
    private void logUsage(Usage usage) {
        log.info("model={} prompt={} cache_creation_input_tokens={} cache_read_input_tokens={} input_tokens={}",
                model,
                promptVersion,
                usage.cacheCreationInputTokens().orElse(0L),
                usage.cacheReadInputTokens().orElse(0L),
                usage.inputTokens());
    }

    // Messages are always sent as block lists, so one looks the same when new and when in history.
    private static TextBlockParam textBlock(String text) {
        return TextBlockParam.builder().text(text).build();
    }

    private static MessageParam assistantMessage(TextBlockParam block) {
        return MessageParam.ofAssistantOfContentBlockParams(List.of(ContentBlockParam.ofText(block)));
    }
}
