package dev.ccdf.lab03;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** A prompt file: a first line {@code version: <name>-v<N>}, then the text. */
record PromptFile(String version, String text) {

    private static final String VERSION_PREFIX = "version:";

    static PromptFile read(Resource file) throws IOException {
        String content = file.getContentAsString(StandardCharsets.UTF_8);
        String firstLine = content.lines().findFirst().orElse("");
        if (!firstLine.startsWith(VERSION_PREFIX)) {
            throw new IllegalStateException("Prompt file must start with a 'version:' line: " + file);
        }
        // The version line is for our logs, so it is not part of the text sent to the model.
        return new PromptFile(
                firstLine.substring(VERSION_PREFIX.length()).strip(),
                content.substring(firstLine.length()).strip());
    }
}
