package dev.ccdf.lab01;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Calls the real API, so it exists only when the "run" profile is active. */
@Component
@Profile("run")
public class Lab01Runner implements CommandLineRunner {

    private final CodingAssistant assistant;
    private final Resource questionsFile;

    public Lab01Runner(
            CodingAssistant assistant,
            @Value("${claude.questions-file}") Resource questionsFile) {
        this.assistant = assistant;
        this.questionsFile = questionsFile;
    }

    @Override
    public void run(String... args) throws IOException {
        List<String> questions = questionsFile.getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .skip(1) // the version line
                .filter(line -> !line.isBlank())
                .toList();

        for (int i = 0; i < questions.size(); i++) {
            String answer = assistant.ask(questions.get(i));
            System.out.printf("%n=== %d. %s%n", i + 1, questions.get(i));
            answer.lines().limit(3).forEach(System.out::println);
        }
    }
}
