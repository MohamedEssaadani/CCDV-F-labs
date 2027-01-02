package dev.ccdf.lab03;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalibrationPairTest {

    @Test
    void readsTenPairsAboutTheTestTickets() throws IOException {
        List<CalibrationPair> pairs = CalibrationPair.readAll(new ClassPathResource("calibration.json"));
        Map<String, String> complaints = TestTicket.readAll(new ClassPathResource("tickets.json")).stream()
                .collect(Collectors.toMap(TestTicket::id, TestTicket::text));

        assertEquals(10, pairs.size());
        assertEquals(10, pairs.stream().map(CalibrationPair::id).distinct().count());
        for (CalibrationPair pair : pairs) {
            assertEquals(complaints.get(pair.ticketId()), pair.complaint(), pair.id());
        }
    }

    // Empty is allowed, so the test passes before and after the verdicts are filled in.
    @Test
    void humanVerdictsArePassFailOrNotFilledInYet() throws IOException {
        for (CalibrationPair pair : CalibrationPair.readAll(new ClassPathResource("calibration.json"))) {
            CalibrationPair.HumanVerdict verdict = pair.humanVerdict();
            Stream.of(verdict.keepsKeyFacts(), verdict.inventsNothing(), verdict.showsUrgency())
                    .forEach(value -> assertTrue(List.of("", "pass", "fail").contains(value), pair.id()));
        }
    }
}
