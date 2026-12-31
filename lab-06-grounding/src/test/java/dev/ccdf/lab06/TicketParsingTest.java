package dev.ccdf.lab06;

import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Uses only the SDK's structured output types, with no mocks. */
class TicketParsingTest {

    @Test
    void parsesASampleResponseIntoATicket() {
        // Building the params derives the schema from the record and validates it.
        StructuredMessageCreateParams<Ticket> params = MessageCreateParams.builder()
                .model("test-model")
                .maxTokens(100)
                .outputConfig(Ticket.class)
                .addUserMessage("My transfer never arrived")
                .build();
        assertTrue(params.rawParams().outputConfig().orElseThrow().format().isPresent());

        StructuredMessage<Ticket> response = new StructuredMessage<>(Ticket.class, Responses.message("end_turn", """
                [{"type":"text","text":"{\\"category\\":\\"TRANSFER\\",\\"urgent\\":false}"}]
                """));

        Ticket ticket = response.content().getFirst().text().orElseThrow().text();

        assertEquals(new Ticket(Ticket.Category.TRANSFER, false), ticket);
    }
}
