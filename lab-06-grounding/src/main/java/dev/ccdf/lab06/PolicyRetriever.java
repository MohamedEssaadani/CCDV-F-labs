package dev.ccdf.lab06;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Keeps the policy paragraphs in memory and picks those that share words with a question.
 * The file has one "## name" heading per policy and a blank line between paragraphs.
 */
@Component
public class PolicyRetriever {

    /** The relevant paragraphs of one policy, in the order they have in the file. */
    public record Policy(String name, List<String> chunks) {
    }

    private record Chunk(int position, String policy, String text, Set<String> words) {
    }

    private record Scored(Chunk chunk, long score) {
    }

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "at", "bank", "be", "by", "can", "do", "doe", "for", "from", "get",
            "have", "how", "i", "if", "in", "is", "it", "long", "many", "me", "much", "my", "of", "on",
            "or", "policy", "take", "the", "to", "what", "when", "where", "which", "will", "with", "you");

    private final List<Chunk> chunks = new ArrayList<>();
    private final int minScore;
    private final int maxChunks;

    public PolicyRetriever(
            @Value("${claude.policies-file}") Resource policiesFile,
            @Value("${claude.retriever.min-score}") int minScore,
            @Value("${claude.retriever.max-chunks}") int maxChunks) throws IOException {
        this.minScore = minScore;
        this.maxChunks = maxChunks;
        load(policiesFile.getContentAsString(StandardCharsets.UTF_8));
    }

    /** The best matching paragraphs, grouped by policy, the best policy first. Empty if none match. */
    public List<Policy> retrieve(String question) {
        Set<String> asked = words(question);
        List<Chunk> best = chunks.stream()
                .map(chunk -> new Scored(chunk, asked.stream().filter(chunk.words()::contains).count()))
                .filter(scored -> scored.score() >= minScore)
                // The sort is stable, so equal scores keep the file order.
                .sorted(Comparator.comparingLong(Scored::score).reversed())
                .limit(maxChunks)
                .map(Scored::chunk)
                .toList();

        Map<String, List<Chunk>> byPolicy = best.stream()
                .collect(Collectors.groupingBy(Chunk::policy, LinkedHashMap::new, Collectors.toList()));
        return byPolicy.entrySet().stream()
                .map(entry -> new Policy(entry.getKey(), entry.getValue().stream()
                        .sorted(Comparator.comparingInt(Chunk::position))
                        .map(Chunk::text)
                        .toList()))
                .toList();
    }

    private void load(String content) {
        String policy = null;
        for (String block : content.split("\\R\\s*\\R")) {
            String text = block.strip();
            if (text.startsWith("## ")) {
                policy = text.substring(3).strip();
            } else if (!text.isEmpty()) {
                if (policy == null) {
                    throw new IllegalStateException("The policies file must start with a '## name' heading");
                }
                chunks.add(new Chunk(chunks.size(), policy, text, words(text)));
            }
        }
    }

    // Lower case, without common words. A final "s" is dropped so that "cards" matches "card".
    private static Set<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .map(word -> word.length() > 3 && word.endsWith("s") ? word.substring(0, word.length() - 1) : word)
                .filter(word -> !word.isEmpty() && !STOP_WORDS.contains(word))
                .collect(Collectors.toSet());
    }
}
