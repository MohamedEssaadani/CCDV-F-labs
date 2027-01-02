package dev.ccdf.lab03;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The judge is a mock, so nothing is sent. The verdicts here are made up, not the calibration file. */
class JudgeRunnerTest {

    private final Judge judge = mock(Judge.class);

    @Test
    void judgesEveryPair() throws IOException {
        when(judge.judge(anyString(), anyString()))
                .thenReturn(new JudgeCall(Call.Status.API_ERROR, null, "AnthropicIoException"));

        JudgeReport report = new JudgeRunner(judge, calibration("pass")).evaluate();

        verify(judge).judge("complaint", "summary");
        assertEquals(1, report.apiErrors().size());
    }

    @Test
    void stopsBeforeAnyCallWhenAVerdictIsEmptyOrMisspelled() {
        for (String value : new String[] {"", "Pass", "yes"}) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> new JudgeRunner(judge, calibration(value)));

            assertTrue(error.getMessage().contains("C01 keeps key facts"), error.getMessage());
        }
        verifyNoInteractions(judge);
    }

    private static Resource calibration(String keepsKeyFacts) {
        return new ByteArrayResource("""
                [{"id":"C01","ticket_id":"T01","complaint":"complaint","summary":"summary",
                  "human_verdict":{"keeps_key_facts":"%s","invents_nothing":"pass","shows_urgency":"fail"}}]
                """.formatted(keepsKeyFacts).getBytes());
    }
}
