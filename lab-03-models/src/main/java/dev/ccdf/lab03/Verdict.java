package dev.ccdf.lab03;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** The judge's answer. The SDK derives the JSON schema of the structured output from this record. */
public record Verdict(Criterion keepsKeyFacts, Criterion inventsNothing, Criterion showsUrgency) {

    public enum Result {
        PASS, FAIL
    }

    // The reason comes first, so the model explains before it decides.
    @JsonPropertyOrder({"reason", "result"})
    public record Criterion(String reason, Result result) {
    }
}
