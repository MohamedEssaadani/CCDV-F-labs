package dev.ccdf.lab03;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;

import java.io.IOException;

/** Builds real SDK messages from JSON shaped like the API's responses. */
final class Responses {

    private Responses() {
    }

    /** @param content the JSON array of content blocks */
    static Message message(String stopReason, String content) {
        String json = """
                {"id":"msg_1","type":"message","role":"assistant","model":"test-model",
                 "content":%s,"stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":10,"output_tokens":5}}
                """.formatted(content, stopReason);
        try {
            return ObjectMappers.jsonMapper().readValue(json, Message.class);
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
    }
}
