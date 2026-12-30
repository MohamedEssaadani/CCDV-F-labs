package dev.ccdf.lab02;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.ObjectMappers;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.anthropic.models.messages.batches.MessageBatch;
import com.anthropic.models.messages.batches.MessageBatchIndividualResponse;
import com.anthropic.services.blocking.MessageService;
import com.anthropic.services.blocking.messages.BatchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. */
@ExtendWith(OutputCaptureExtension.class)
class BatchRunnerTest {

    private final BatchService batches = mock(BatchService.class);
    private final AnthropicClient client = mock(AnthropicClient.class);

    BatchRunnerTest() {
        MessageService messages = mock(MessageService.class);
        when(client.messages()).thenReturn(messages);
        when(messages.batches()).thenReturn(batches);
    }

    @Test
    void sendsTwentyRequestsWithUniqueIdsAndTheConfiguredModelAndSystemPrompt() throws Exception {
        batchIsCreatedAs(MessageBatch.ProcessingStatus.ENDED);
        resultsAre();

        runner(Duration.ofSeconds(1)).process();

        ArgumentCaptor<BatchCreateParams> captor = ArgumentCaptor.forClass(BatchCreateParams.class);
        verify(batches).create(captor.capture());
        List<BatchCreateParams.Request> requests = captor.getValue().requests();
        assertEquals(20, requests.size());
        assertEquals(20, requests.stream().map(BatchCreateParams.Request::customId).distinct().count());
        String systemPrompt = PromptFile.read(new ClassPathResource("prompts/coding-rules.md")).text();
        for (BatchCreateParams.Request request : requests) {
            assertEquals("test-model", request.params().model().asString());
            assertEquals(100, request.params().maxTokens());
            assertEquals(systemPrompt, request.params().system().orElseThrow().asString());
        }
    }

    @Test
    void matchesResultsByCustomIdAndCountsEveryType(CapturedOutput output) throws Exception {
        batchIsCreatedAs(MessageBatch.ProcessingStatus.ENDED);
        resultsAre(
                succeeded("question-03", "third"),
                result("question-02", """
                        {"type":"errored","error":{"type":"error",
                         "error":{"type":"invalid_request_error","message":"bad request"}}}"""),
                result("question-05", """
                        {"type":"expired"}"""),
                succeeded("question-01", "first"),
                result("question-04", """
                        {"type":"canceled"}"""));

        Map<String, BatchRunner.Outcome> outcomes = runner(Duration.ofSeconds(1)).process();

        assertOutcome(outcomes.get("question-01"),
                "Write a Java record for a price with a currency.", BatchRunner.Type.SUCCEEDED, "first");
        assertOutcome(outcomes.get("question-03"),
                "Why should I compare BigDecimal values with compareTo?", BatchRunner.Type.SUCCEEDED, "third");
        assertOutcome(outcomes.get("question-02"),
                "How do I round a BigDecimal to two decimal places?",
                BatchRunner.Type.ERRORED, "invalid_request_error: bad request");
        assertTrue(output.getOut().contains("summary: succeeded=2 errored=1 canceled=1 expired=1"));
        assertTrue(output.getOut().contains("No result for question-06"));
    }

    @Test
    void pollsUntilTheBatchHasEnded() throws Exception {
        batchIsCreatedAs(MessageBatch.ProcessingStatus.IN_PROGRESS);
        MessageBatch running = batch(MessageBatch.ProcessingStatus.IN_PROGRESS);
        MessageBatch ended = batch(MessageBatch.ProcessingStatus.ENDED);
        when(batches.retrieve("batch-1")).thenReturn(running, ended);
        resultsAre();

        runner(Duration.ofSeconds(5)).process();

        verify(batches, times(2)).retrieve("batch-1");
    }

    @Test
    void givesUpAfterTheMaximumWaitWithoutCanceling() {
        batchIsCreatedAs(MessageBatch.ProcessingStatus.IN_PROGRESS);
        MessageBatch running = batch(MessageBatch.ProcessingStatus.IN_PROGRESS);
        when(batches.retrieve("batch-1")).thenReturn(running);

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> runner(Duration.ofMillis(20)).process());

        assertTrue(error.getMessage().contains("batch-1"));
        verify(batches, never()).resultsStreaming(anyString());
        verify(batches, never()).cancel(anyString());
    }

    @Test
    void existsOnlyWithTheBatchProfile() {
        ApplicationContextRunner context = new ApplicationContextRunner()
                .withInitializer(c -> c.getBeanFactory()
                        .setConversionService(ApplicationConversionService.getSharedInstance()))
                .withBean(AnthropicClient.class, () -> client)
                .withUserConfiguration(BatchRunner.class)
                .withPropertyValues(
                        "claude.model=test-model",
                        "claude.max-tokens=100",
                        "claude.prompt-file=classpath:prompts/coding-rules.md",
                        "claude.batch.questions-file=classpath:prompts/batch-questions.md",
                        "claude.batch.poll-interval=1s",
                        "claude.batch.max-wait=1m");

        context.run(c -> assertTrue(c.getBeansOfType(BatchRunner.class).isEmpty()));
        context.withPropertyValues("spring.profiles.active=batch")
                .run(c -> assertEquals(1, c.getBeansOfType(BatchRunner.class).size()));
    }

    private BatchRunner runner(Duration maxWait) throws IOException {
        return new BatchRunner(client, "test-model", 100,
                new ClassPathResource("prompts/coding-rules.md"),
                new ClassPathResource("prompts/batch-questions.md"),
                Duration.ofMillis(1), maxWait);
    }

    private static void assertOutcome(
            BatchRunner.Outcome outcome, String question, BatchRunner.Type type, String detail) {
        assertEquals(new BatchRunner.Outcome(question, type, detail), outcome);
    }

    private static MessageBatch batch(MessageBatch.ProcessingStatus status) {
        MessageBatch batch = mock(MessageBatch.class);
        when(batch.id()).thenReturn("batch-1");
        when(batch.processingStatus()).thenReturn(status);
        return batch;
    }

    private void batchIsCreatedAs(MessageBatch.ProcessingStatus status) {
        MessageBatch created = batch(status);
        when(batches.create(any(BatchCreateParams.class))).thenReturn(created);
    }

    @SuppressWarnings("unchecked")
    private void resultsAre(MessageBatchIndividualResponse... results) {
        StreamResponse<MessageBatchIndividualResponse> response = mock(StreamResponse.class);
        when(response.stream()).thenReturn(Stream.of(results));
        when(batches.resultsStreaming("batch-1")).thenReturn(response);
    }

    private static MessageBatchIndividualResponse succeeded(String customId, String answer) {
        return result(customId, """
                {"type":"succeeded","message":{"id":"msg_1","type":"message","role":"assistant",
                 "model":"test-model","content":[{"type":"text","text":"%s"}],
                 "stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":1,"output_tokens":1}}}""".formatted(answer));
    }

    private static MessageBatchIndividualResponse result(String customId, String result) {
        try {
            return ObjectMappers.jsonMapper().readValue(
                    "{\"custom_id\":\"%s\",\"result\":%s}".formatted(customId, result),
                    MessageBatchIndividualResponse.class);
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
    }
}
