package dev.ccdf.lab03;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.StructuredTextBlock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;

@Service
class Classifier {

    private static final Logger log = LoggerFactory.getLogger(Classifier.class);

    private final AnthropicClient client;
    private final long maxTokens;
    private final PromptFile prompt;

    Classifier(
            AnthropicClient client,
            @Value("${claude.classify-prompt-file}") Resource promptFile,
            @Value("${claude.max-tokens}") long maxTokens) throws IOException {
        this.client = client;
        this.maxTokens = maxTokens;
        this.prompt = PromptFile.read(promptFile);
    }

    String promptVersion() {
        return prompt.version();
    }

    /**
     * Classifies one complaint. Errors that every later call would also hit (bad key, bad request,
     * unknown model) are thrown, so the comparison stops instead of reporting nonsense.
     */
    Call classify(Run run, String complaint) {
        StructuredMessageCreateParams<Ticket> params = MessageCreateParams.builder()
                .model(run.model())
                .maxTokens(maxTokens)
                .system(prompt.text())
                .outputConfig(StructuredOutputConfig.<Ticket>builder()
                        .format(Ticket.class)
                        .effort(OutputConfig.Effort.of(run.effort()))
                        .build())
                .addUserMessage(complaint)
                .build();

        long start = System.nanoTime();
        StructuredMessage<Ticket> response;
        try {
            // The latency includes the SDK's own retries.
            response = client.messages().create(params);
        } catch (AnthropicException e) {
            if (!isApiError(e)) {
                throw e;
            }
            log.warn("API error from {}: {}", run.model(), e.toString());
            return new Call(Call.Status.API_ERROR, null, e.getClass().getSimpleName(), 0, 0, since(start));
        }
        Duration latency = since(start);
        long input = response.usage().inputTokens();
        long output = response.usage().outputTokens();

        // Checked before parsing: a cut-off or refused answer need not match the schema.
        StopReason stopReason = response.stopReason().orElse(null);
        if (!StopReason.END_TURN.equals(stopReason)) {
            String reason = stopReason == null ? "none" : stopReason.asString();
            return failure("stop_reason " + reason, input, output, latency);
        }

        try {
            // Thinking blocks can come first. The last text block holds the JSON.
            Ticket ticket = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .reduce((earlier, last) -> last)
                    .map(StructuredTextBlock::text)
                    .orElse(null);
            if (ticket == null || ticket.category() == null) {
                return failure("unreadable output", input, output, latency);
            }
            return new Call(Call.Status.OK, ticket, null, input, output, latency);
        } catch (AnthropicInvalidDataException e) {
            return failure("unreadable output", input, output, latency);
        }
    }

    private static boolean isApiError(AnthropicException e) {
        if (e instanceof AnthropicIoException || e instanceof AnthropicRetryableException) {
            return true;
        }
        // 429 is the rate limit, 5xx covers server errors and "overloaded".
        return e instanceof AnthropicServiceException service
                && (service.statusCode() == 429 || service.statusCode() >= 500);
    }

    private static Call failure(String detail, long input, long output, Duration latency) {
        return new Call(Call.Status.MODEL_FAILURE, null, detail, input, output, latency);
    }

    private static Duration since(long start) {
        return Duration.ofNanos(System.nanoTime() - start);
    }
}
