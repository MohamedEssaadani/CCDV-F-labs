package dev.ccdf.lab02;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.ErrorObject;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.anthropic.models.messages.batches.MessageBatch;
import com.anthropic.models.messages.batches.MessageBatchIndividualResponse;
import com.anthropic.models.messages.batches.MessageBatchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Sends the questions as one Message Batch. Calls the real API, so it needs the "batch" profile. */
@Component
@Profile("batch")
public class BatchRunner implements CommandLineRunner {

    enum Type { SUCCEEDED, ERRORED, CANCELED, EXPIRED }

    /** What happened to one request: the answer, the error, or nothing for the other types. */
    record Outcome(String question, Type type, String detail) {
    }

    private static final Logger log = LoggerFactory.getLogger(BatchRunner.class);

    private final AnthropicClient client;
    private final String model;
    private final long maxTokens;
    private final PromptFile systemPrompt;
    private final PromptFile questions;
    private final Duration pollInterval;
    private final Duration maxWait;

    public BatchRunner(
            AnthropicClient client,
            @Value("${claude.model}") String model,
            @Value("${claude.max-tokens}") long maxTokens,
            @Value("${claude.prompt-file}") Resource promptFile,
            @Value("${claude.batch.questions-file}") Resource questionsFile,
            @Value("${claude.batch.poll-interval}") Duration pollInterval,
            @Value("${claude.batch.max-wait}") Duration maxWait) throws IOException {
        if (!pollInterval.isPositive()) {
            throw new IllegalArgumentException("claude.batch.poll-interval must be positive");
        }
        this.client = client;
        this.model = model;
        this.maxTokens = maxTokens;
        this.systemPrompt = PromptFile.read(promptFile);
        this.questions = PromptFile.read(questionsFile);
        this.pollInterval = pollInterval;
        this.maxWait = maxWait;
    }

    @Override
    public void run(String... args) throws InterruptedException {
        process();
    }

    /** Submits the batch, waits for it and returns the outcomes by custom_id. */
    Map<String, Outcome> process() throws InterruptedException {
        Map<String, String> requests = requests();
        MessageBatch batch = client.messages().batches().create(params(requests));
        log.info("Submitted batch {}: requests={} model={} prompt={} questions={}",
                batch.id(), requests.size(), model, systemPrompt.version(), questions.version());

        waitUntilEnded(batch);
        Map<String, Outcome> outcomes = readResults(batch.id(), requests);
        logSummary(batch.id(), requests, outcomes);
        return outcomes;
    }

    /** One question per line, with a unique custom_id for each. */
    private Map<String, String> requests() {
        List<String> lines = questions.text().lines().filter(line -> !line.isBlank()).toList();
        Map<String, String> requests = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            requests.put("question-%02d".formatted(i + 1), lines.get(i));
        }
        return requests;
    }

    private BatchCreateParams params(Map<String, String> requests) {
        BatchCreateParams.Builder batch = BatchCreateParams.builder();
        requests.forEach((customId, question) -> batch.addRequest(BatchCreateParams.Request.builder()
                .customId(customId)
                .params(BatchCreateParams.Request.Params.builder()
                        .model(model)
                        .maxTokens(maxTokens)
                        .system(systemPrompt.text())
                        .addUserMessage(question)
                        .build())
                .build()));
        return batch.build();
    }

    private void waitUntilEnded(MessageBatch batch) throws InterruptedException {
        long deadline = System.nanoTime() + maxWait.toNanos();
        String id = batch.id();
        while (!MessageBatch.ProcessingStatus.ENDED.equals(batch.processingStatus())) {
            Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
            if (!remaining.isPositive()) {
                // Not canceled: the unfinished requests would be lost.
                throw new IllegalStateException(
                        "Batch " + id + " did not end within " + maxWait + ". It is still running.");
            }
            Thread.sleep(remaining.compareTo(pollInterval) < 0 ? remaining : pollInterval);
            batch = client.messages().batches().retrieve(id);
            log.info("Batch {}: processing_status={}", id, batch.processingStatus().asString());
        }
    }

    /** Results can come back in any order, so each one is matched by its custom_id. */
    private Map<String, Outcome> readResults(String batchId, Map<String, String> requests) {
        Map<String, Outcome> outcomes = new LinkedHashMap<>();
        try (StreamResponse<MessageBatchIndividualResponse> results =
                     client.messages().batches().resultsStreaming(batchId)) {
            results.stream().forEach(response -> {
                String customId = response.customId();
                String question = requests.get(customId);
                if (question == null) {
                    log.warn("Ignoring a result with an unknown custom_id: {}", customId);
                    return;
                }
                outcomes.put(customId, outcome(customId, question, response.result()));
            });
        }
        return outcomes;
    }

    private Outcome outcome(String customId, String question, MessageBatchResult result) {
        if (result.isSucceeded()) {
            Message message = result.asSucceeded().message();
            String answer = message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(block -> block.text())
                    .collect(Collectors.joining());
            log.info("{} succeeded: {} -> {}", customId, question, answer.lines().findFirst().orElse(""));
            if (message.stopReason().filter(StopReason.MAX_TOKENS::equals).isPresent()) {
                log.warn("{} was cut off: it reached max_tokens={}", customId, maxTokens);
            }
            return new Outcome(question, Type.SUCCEEDED, answer);
        }
        if (result.isErrored()) {
            ErrorObject error = result.asErrored().error().error();
            String detail = error.type().asString() + ": " + error.message();
            log.warn("{} errored: {} -> {}", customId, question, detail);
            return new Outcome(question, Type.ERRORED, detail);
        }
        Type type = result.isCanceled() ? Type.CANCELED : result.isExpired() ? Type.EXPIRED : null;
        if (type == null) {
            throw new IllegalStateException("Unknown result type for " + customId);
        }
        log.warn("{} {}: {}", customId, type.name().toLowerCase(), question);
        return new Outcome(question, type, "");
    }

    private void logSummary(String batchId, Map<String, String> requests, Map<String, Outcome> outcomes) {
        String counts = Arrays.stream(Type.values())
                .map(type -> type.name().toLowerCase() + "="
                        + outcomes.values().stream().filter(o -> o.type() == type).count())
                .collect(Collectors.joining(" "));
        log.info("Batch {} summary: {}", batchId, counts);
        requests.keySet().stream()
                .filter(customId -> !outcomes.containsKey(customId))
                .forEach(customId -> log.warn("No result for {}", customId));
    }
}
