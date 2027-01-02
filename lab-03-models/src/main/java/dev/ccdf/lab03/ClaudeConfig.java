package dev.ccdf.lab03;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ClaudeConfig {

    @Bean
    public AnthropicClient anthropicClient(
            @Value("${claude.max-retries}") int maxRetries,
            @Value("${claude.timeout}") Duration timeout) {
        return AnthropicOkHttpClient.builder()
                // Reads ANTHROPIC_API_KEY (and other ANTHROPIC_* settings) from the environment.
                .fromEnv()
                // Retries transient failures (connection errors, 429, 5xx) with backoff.
                .maxRetries(maxRetries)
                // Time limit for each attempt, so retries can add up to more than this.
                .timeout(timeout)
                // Creates the thread-safe client that the whole application shares.
                .build();
    }
}
