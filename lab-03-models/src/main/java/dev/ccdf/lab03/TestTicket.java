package dev.ccdf.lab03;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** One complaint and the answer we expect. {@code hard} only marks the tricky ones for the reader. */
record TestTicket(String id, String text, Ticket.Category category, boolean urgent, boolean fraud, boolean hard) {

    static List<TestTicket> readAll(Resource file) throws IOException {
        // A misspelt or missing field must not silently become false.
        ObjectMapper mapper = new ObjectMapper()
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);
        try (InputStream in = file.getInputStream()) {
            return mapper.readValue(in, new TypeReference<List<TestTicket>>() {
            });
        }
    }
}
