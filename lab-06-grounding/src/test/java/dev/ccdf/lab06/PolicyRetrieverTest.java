package dev.ccdf.lab06;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyRetrieverTest {

    private final PolicyRetriever retriever;

    PolicyRetrieverTest() throws IOException {
        retriever = new PolicyRetriever(new ClassPathResource("policies/bank-policies.md"), 1, 4);
    }

    @Test
    void picksTheMatchingParagraphsUnderTheirPolicyName() {
        List<PolicyRetriever.Policy> policies = retriever.retrieve("What is the early repayment charge?");

        assertEquals(1, policies.size());
        assertEquals("Loan policy", policies.getFirst().name());
        assertTrue(policies.getFirst().chunks().getFirst().startsWith("A personal loan"));
    }

    @Test
    void findsNothingForAnUnrelatedQuestion() {
        assertEquals(List.of(), retriever.retrieve("Do you sell concert tickets?"));
    }
}
