package dev.ccdf.lab06;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredTextBlock;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
public class TicketService {

    /** Either a ticket (status "ok") or the reason why a person has to look at the complaint. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(String status, Ticket ticket, String reason) {

        static Result ok(Ticket ticket) {
            return new Result("ok", ticket, null);
        }

        static Result needsReview(String reason) {
            return new Result("needs review", null, reason);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(TicketService.class);

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;
    private final PromptFile prompt;

    public TicketService(
            AnthropicClient client,
            @Value("${claude.model}") String model,
            @Value("${claude.classify-prompt-file}") Resource promptFile,
            @Value("${claude.max-tokens}") long maxTokens) throws IOException {
        this.client = client;
        this.model = model;
        this.maxTokens = maxTokens;
        this.prompt = PromptFile.read(promptFile);
    }

    public Result classify(String complaint) {
        StructuredMessageCreateParams<Ticket> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(prompt.text())
                .outputConfig(Ticket.class)
                .addUserMessage(complaint)
                .build();

        StructuredMessage<Ticket> response = client.messages().create(params);

        // Checked before parsing: a cut-off or refused answer need not match the schema.
        StopReason stopReason = response.stopReason().orElse(null);
        String reason = stopReason == null ? "none" : stopReason.asString();
        log.info("model={} prompt={} stop_reason={}", model, prompt.version(), reason);
        if (!StopReason.END_TURN.equals(stopReason)) {
            return Result.needsReview(reason);
        }

        try {
            // Thinking blocks can come first. The last text block holds the JSON.
            return response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .reduce((earlier, last) -> last)
                    .map(StructuredTextBlock::text)
                    .map(Result::ok)
                    .orElseGet(() -> Result.needsReview("no text in the answer"));
        } catch (AnthropicInvalidDataException e) {
            log.warn("The answer did not match the Ticket schema", e);
            return Result.needsReview("invalid output");
        }
    }
}
