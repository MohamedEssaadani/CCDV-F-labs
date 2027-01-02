package dev.ccdf.lab03;

/** The model's answer. The SDK derives the JSON schema of the structured output from this record. */
public record Ticket(Category category, boolean urgent) {

    public enum Category {
        CARD, LOAN, TRANSFER, OTHER
    }
}
