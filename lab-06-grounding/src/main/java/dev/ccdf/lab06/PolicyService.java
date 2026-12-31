package dev.ccdf.lab06;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.CitationsConfigParam;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.ContentBlockSource;
import com.anthropic.models.messages.ContentBlockSourceContent;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Answers from the retrieved policy paragraphs, with citations. No structured output here. */
@Service
public class PolicyService {

    /** Block indexes count within the document that was sent; the end index is exclusive. */
    public record Citation(
            @JsonProperty("cited_text") String citedText,
            @JsonProperty("document_title") String documentTitle,
            @JsonProperty("start_block_index") long startBlockIndex,
            @JsonProperty("end_block_index") long endBlockIndex) {
    }

    /** Status is "ok", "no relevant policy" or "needs review". */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(String status, String answer, List<Citation> citations, String reason) {

        static Result ok(String answer, List<Citation> citations) {
            return new Result("ok", answer, citations, null);
        }

        static Result noRelevantPolicy() {
            return new Result("no relevant policy", "No relevant policy was found.", List.of(), null);
        }

        static Result needsReview(String reason) {
            return new Result("needs review", null, List.of(), reason);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(PolicyService.class);

    private final AnthropicClient client;
    private final PolicyRetriever retriever;
    private final String model;
    private final long maxTokens;
    private final PromptFile prompt;

    public PolicyService(
            AnthropicClient client,
            PolicyRetriever retriever,
            @Value("${claude.model}") String model,
            @Value("${claude.ask-prompt-file}") Resource promptFile,
            @Value("${claude.max-tokens}") long maxTokens) throws IOException {
        this.client = client;
        this.retriever = retriever;
        this.model = model;
        this.maxTokens = maxTokens;
        this.prompt = PromptFile.read(promptFile);
    }

    public Result ask(String question) {
        List<PolicyRetriever.Policy> policies = retriever.retrieve(question);
        if (policies.isEmpty()) {
            return Result.noRelevantPolicy();
        }

        List<ContentBlockParam> content = new ArrayList<>();
        policies.forEach(policy -> content.add(ContentBlockParam.ofDocument(document(policy))));
        content.add(ContentBlockParam.ofText(TextBlockParam.builder().text(question).build()));

        Message response = client.messages().create(MessageCreateParams.builder()
                .model(model)
                .maxTokens(maxTokens)
                .system(prompt.text())
                .addMessage(MessageParam.ofUserOfContentBlockParams(content))
                .build());

        StopReason stopReason = response.stopReason().orElse(null);
        String reason = stopReason == null ? "none" : stopReason.asString();
        log.info("model={} prompt={} stop_reason={}", model, prompt.version(), reason);
        if (!StopReason.END_TURN.equals(stopReason)) {
            return Result.needsReview(reason);
        }

        // With citations the answer is split into several text blocks.
        List<TextBlock> blocks = response.content().stream()
                .flatMap(block -> block.text().stream())
                .toList();
        String answer = blocks.stream().map(TextBlock::text).collect(Collectors.joining());
        List<Citation> citations = blocks.stream()
                .flatMap(block -> block.citations().stream().flatMap(List::stream))
                .flatMap(citation -> citation.contentBlockLocation().stream())
                .map(location -> new Citation(
                        location.citedText(),
                        location.documentTitle().orElse(""),
                        location.startBlockIndex(),
                        location.endBlockIndex()))
                .toList();
        return Result.ok(answer, citations);
    }

    // One custom content document per policy: each paragraph is a block that can be cited.
    private static DocumentBlockParam document(PolicyRetriever.Policy policy) {
        List<ContentBlockSourceContent> blocks = policy.chunks().stream()
                .map(chunk -> ContentBlockSourceContent.ofText(TextBlockParam.builder().text(chunk).build()))
                .toList();
        return DocumentBlockParam.builder()
                .source(ContentBlockSource.builder().contentOfBlockSource(blocks).build())
                .title(policy.name())
                .citations(CitationsConfigParam.builder().enabled(true).build())
                .build();
    }
}
