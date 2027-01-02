package dev.ccdf.lab03;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** A complaint, a summary of it, and what a person thinks of that summary. */
record CalibrationPair(
        String id,
        @JsonProperty("ticket_id") String ticketId,
        String complaint,
        String summary,
        @JsonProperty("human_verdict") HumanVerdict humanVerdict) {

    /** Each value is "pass" or "fail", or empty until someone has filled it in. */
    record HumanVerdict(
            @JsonProperty("keeps_key_facts") String keepsKeyFacts,
            @JsonProperty("invents_nothing") String inventsNothing,
            @JsonProperty("shows_urgency") String showsUrgency) {
    }

    static List<CalibrationPair> readAll(Resource file) throws IOException {
        ObjectMapper mapper = new ObjectMapper()
                .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_NULL_CREATOR_PROPERTIES);
        try (InputStream in = file.getInputStream()) {
            return mapper.readValue(in, new TypeReference<List<CalibrationPair>>() {
            });
        }
    }
}
