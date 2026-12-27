# ccdf-labs

Java labs for the Claude Certified Developer Foundations exam.
Each lab is a separate Maven project in its own folder: lab-01-surfaces, lab-02-streaming-cache, and so on.

## Stack
- Java 21, Spring Boot 3.x, Maven.
- Official Anthropic Java SDK: com.anthropic:anthropic-java.
- Package per lab: dev.ccdf.lab01, dev.ccdf.lab02, ...

## Rules
- All money amounts are BigDecimal, never double.
- The model ID and prompts live in config (application.yml, files under src/main/resources/prompts), never hard-coded in Java.
- Every prompt file starts with a line `version: <name>-v<N>`. Bump N on any change.
- Read the API key only from the ANTHROPIC_API_KEY environment variable. Never write a key into any file.
- Never invent a library version. If you don't know the current one, leave a placeholder and tell me.
- I have no API key yet: don't run anything that calls the real API. Check work with `mvn -q compile` and unit tests.
- Keep each lab small: only the classes the lab needs, no extra layers.

## Workflow
- Change one step at a time and show me the plan before editing several files.
- One Git commit per finished step, message like `lab01: step 2 client bean`.
