package dev.ccdf.lab06;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.services.blocking.MessageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The client is a mock, so no test calls the real API. */
class PolicyServiceTest {

    private final AnthropicClient client = mock(AnthropicClient.class);
    private final MessageService messages = mock(MessageService.class);
    private PolicyService service;

    @BeforeEach
    void setUp() throws IOException {
        PolicyRetriever retriever =
                new PolicyRetriever(new ClassPathResource("policies/bank-policies.md"), 1, 4);
        service = new PolicyService(client, retriever, "test-model",
                new ByteArrayResource("version: test-v1\n\nAnswer from the documents.".getBytes()), 100);
    }

    @Test
    void returnsTheAnswerWithItsCitations() {
        respondWith("end_turn", """
                [{"type":"text","text":"You can repay early. "},
                 {"type":"text","text":"The charge is 1 percent.","citations":[
                   {"type":"content_block_location","cited_text":"The early repayment charge is 1 percent.",
                    "document_index":0,"document_title":"Loan policy",
                    "start_block_index":0,"end_block_index":1}]}]
                """);

        PolicyService.Result result = service.ask("What is the early repayment charge?");

        assertEquals(PolicyService.Result.ok("You can repay early. The charge is 1 percent.",
                List.of(new PolicyService.Citation(
                        "The early repayment charge is 1 percent.", "Loan policy", 0, 1))), result);
    }

    @Test
    void sendsOneCitableDocumentPerPolicyThenTheQuestion() {
        respondWith("end_turn", "[]");

        service.ask("Is there a fee for a late loan instalment or a replacement card?");

        ArgumentCaptor<MessageCreateParams> captor = ArgumentCaptor.forClass(MessageCreateParams.class);
        verify(messages).create(captor.capture());
        MessageCreateParams request = captor.getValue();
        List<ContentBlockParam> content = request.messages().getFirst().content().asContentBlockParams();
        List<DocumentBlockParam> documents = content.stream()
                .flatMap(block -> block.document().stream())
                .toList();

        assertEquals(List.of("Card policy", "Loan policy"),
                documents.stream().map(document -> document.title().orElseThrow()).sorted().toList());
        assertTrue(documents.stream()
                .allMatch(document -> document.citations().orElseThrow().enabled().orElse(false)));
        assertTrue(documents.stream().allMatch(document -> document.source().content().isPresent()));
        assertTrue(content.getLast().isText());
        // Citations and structured output cannot be used in the same request.
        assertTrue(request.outputConfig().isEmpty());
    }

    @Test
    void needsReviewWhenTheAnswerIsCutOff() {
        respondWith("max_tokens", """
                [{"type":"text","text":"You can"}]
                """);

        assertEquals(PolicyService.Result.needsReview("max_tokens"), service.ask("Can I repay a loan early?"));
    }

    @Test
    void doesNotCallTheApiWhenNoChunkIsRelevant() {
        assertEquals(PolicyService.Result.noRelevantPolicy(), service.ask("Do you sell concert tickets?"));

        verifyNoInteractions(client);
    }

    private void respondWith(String stopReason, String content) {
        when(client.messages()).thenReturn(messages);
        when(messages.create(any(MessageCreateParams.class)))
                .thenReturn(Responses.message(stopReason, content));
    }
}
