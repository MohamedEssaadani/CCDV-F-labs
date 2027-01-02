package dev.ccdf.lab03;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** What to compare and what it costs, from application.yml. */
@ConfigurationProperties("claude")
record CompareProperties(List<Run> runs, Map<String, Price> prices) {

    /** USD per million tokens. */
    record Price(BigDecimal input, BigDecimal output) {
    }
}
