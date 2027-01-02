package dev.ccdf.lab03;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicInvalidDataException;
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
import java.util.stream.Stream;

/** Asks a model whether a summary of a complaint is good enough. */
@Service
class Judge {

    private static final Logger log = LoggerFactory.getLogger(Judge.class);

    private final AnthropicClient client;
    private final String model;
    private final String effort;
    private final long maxTokens;
    private final PromptFile prompt;

    Judge(
            AnthropicClient client,
            @Value("${claude.judge.model}") String model,
            @Value("${claude.judge.effort}") String effort,
            @Value("${claude.judge.prompt-file}") Resource promptFile,
            @Value("${claude.max-tokens}") long maxTokens) throws IOException {
        this.client = client;
        this.model = model;
        this.effort = effort;
        this.maxTokens = maxTokens;
        this.prompt = PromptFile.read(promptFile);
    }

    String model() {
        return model;
    }

    String promptVersion() {
        return prompt.version();
    }

    /** Like the classifier, throws the errors that every later call would also hit. */
    JudgeCall judge(String complaint, String summary) {
        StructuredMessageCreateParams<Verdict> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(prompt.text())
                .outputConfig(StructuredOutputConfig.<Verdict>builder()
                        .format(Verdict.class)
                        .effort(OutputConfig.Effort.of(effort))
                        .build())
                .addUserMessage("<complaint>\n%s\n</complaint>\n<summary>\n%s\n</summary>"
                        .formatted(escape(complaint), escape(summary)))
                .build();

        StructuredMessage<Verdict> response;
        try {
            response = client.messages().create(params);
        } catch (AnthropicException e) {
            if (!Classifier.isApiError(e)) {
                throw e;
            }
            log.warn("API error from {}: {}", model, e.toString());
            return new JudgeCall(Call.Status.API_ERROR, null, e.getClass().getSimpleName());
        }

        // Checked before parsing: a cut-off or refused answer need not match the schema.
        StopReason stopReason = response.stopReason().orElse(null);
        if (!StopReason.END_TURN.equals(stopReason)) {
            return failure("stop_reason " + (stopReason == null ? "none" : stopReason.asString()));
        }

        try {
            // Thinking blocks can come first. The last text block holds the JSON.
            Verdict verdict = response.content().stream()
                    .flatMap(block -> block.text().stream())
                    .reduce((earlier, last) -> last)
                    .map(StructuredTextBlock::text)
                    .orElse(null);
            if (verdict == null || !isComplete(verdict)) {
                return failure("unreadable output");
            }
            return new JudgeCall(Call.Status.OK, verdict, null);
        } catch (AnthropicInvalidDataException e) {
            return failure("unreadable output");
        }
    }

    /** Without angle brackets, the text cannot close its tag and pass for something outside it. */
    private static String escape(String text) {
        return text.replace("<", "&lt;").replace(">", "&gt;");
    }

    private static boolean isComplete(Verdict verdict) {
        return Stream.of(verdict.keepsKeyFacts(), verdict.inventsNothing(), verdict.showsUrgency())
                .allMatch(c -> c != null && c.reason() != null && c.result() != null);
    }

    private static JudgeCall failure(String detail) {
        return new JudgeCall(Call.Status.MODEL_FAILURE, null, detail);
    }
}
