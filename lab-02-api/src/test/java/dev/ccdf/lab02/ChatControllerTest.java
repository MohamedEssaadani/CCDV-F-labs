package dev.ccdf.lab02;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class ChatControllerTest {

    private final ChatService chatService = mock(ChatService.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new ChatController(chatService, Duration.ofSeconds(5)))
            .build();

    @Test
    void sendsDeltasThenDone() throws Exception {
        when(chatService.chat(eq("Hi"), any())).thenAnswer(call -> {
            Consumer<String> onDelta = call.getArgument(1);
            onDelta.accept(" two\nlines");
            return new ChatService.Result("end_turn", true);
        });

        assertEquals("""
                event:delta
                data:{"text":" two\\nlines"}

                event:done
                data:{"stopReason":"end_turn","saved":true}

                """, chat());
    }

    @Test
    void sendsErrorWhenTheStreamFails() throws Exception {
        when(chatService.chat(eq("Hi"), any())).thenThrow(new IllegalStateException("broken"));

        assertEquals("""
                event:error
                data:{"message":"The answer could not be completed"}

                """, chat());
    }

    private String chat() throws Exception {
        MvcResult result = mvc.perform(post("/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Hi\"}"))
                .andReturn();
        // Waits until the emitter completes.
        result.getAsyncResult(5000);
        return result.getResponse().getContentAsString();
    }
}
