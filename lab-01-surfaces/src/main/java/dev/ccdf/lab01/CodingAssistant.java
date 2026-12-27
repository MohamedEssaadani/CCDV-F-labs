package dev.ccdf.lab01;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Holds a single conversation. The history is not thread-safe. */
@Service
public class CodingAssistant {

    private static final Logger log = LoggerFactory.getLogger(CodingAssistant.class);
    private static final String VERSION_PREFIX = "version:";

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;
    private final String systemPrompt;
    private final String promptVersion;
    private final List<MessageParam> history = new ArrayList<>();
    private int turn;

    public CodingAssistant(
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

    public String ask(String userText) {
        history.add(MessageParam.ofUser(userText));

        MessageCreateParams params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(systemPrompt)
                // The Messages API is stateless: the model only knows what this request contains,
                // so every earlier turn is sent again. Input tokens therefore grow with each turn.
                .messages(history)
                .build();

        Message reply;
        try {
            reply = client.messages().create(params);
        } catch (RuntimeException e) {
            // A failed call must leave the history unchanged, so drop the message added above.
            history.removeLast();
            throw e;
        }
        turn++;

        String text = reply.content().stream()
                .flatMap((ContentBlock block) -> block.text().stream())
                .map(TextBlock::text)
                .collect(Collectors.joining());

        // toParam() keeps every block of the reply, not only the text.
        history.add(reply.toParam());

        log.info("model={} prompt={} turn={} input_tokens={} output_tokens={} stop_reason={}",
                reply.model().asString(),
                promptVersion,
                turn,
                reply.usage().inputTokens(),
                reply.usage().outputTokens(),
                reply.stopReason().map(StopReason::asString).orElse("none"));

        if (reply.stopReason().filter(StopReason.MAX_TOKENS::equals).isPresent()) {
            log.warn("The answer was cut off: it reached max_tokens={}", maxTokens);
        }

        return text;
    }
}
