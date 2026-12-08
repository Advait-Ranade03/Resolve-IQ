package com.resolveiq.ai;

import com.resolveiq.rag.RetrievedChunk;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Local LLM through Spring AI. Ollama constrains decoding to the JSON schema of the result type, and
 * {@link AiResponseParser} still validates everything that comes back.
 */
@Component
public class OllamaAiProvider implements AiProvider {

    private static final Map<String, Object> TRIAGE_SCHEMA = schema(TriageResult.class);
    private static final Map<String, Object> RESOLUTION_SCHEMA = schema(ResolutionResult.class);
    private static final Map<String, Object> ANSWER_SCHEMA = schema(AnswerResult.class);

    private final ChatClient chatClient;
    private final AiResponseParser parser;
    private final PromptSanitizer sanitizer;
    private final String model;
    private final String triagePrompt;
    private final String resolutionPrompt;
    private final String knowledgePrompt;

    public OllamaAiProvider(ChatClient.Builder builder, AiResponseParser parser, PromptSanitizer sanitizer,
                            @Value("${spring.ai.ollama.chat.options.model}") String model,
                            @Value("classpath:prompts/triage-system.st") Resource triagePrompt,
                            @Value("classpath:prompts/resolution-system.st") Resource resolutionPrompt,
                            @Value("classpath:prompts/knowledge-system.st") Resource knowledgePrompt) {
        this.chatClient = builder.build();
        this.parser = parser;
        this.sanitizer = sanitizer;
        this.model = model;
        this.triagePrompt = read(triagePrompt);
        this.resolutionPrompt = read(resolutionPrompt);
        this.knowledgePrompt = read(knowledgePrompt);
    }

    @Override
    public String name() {
        return "ollama";
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public TriageResult triage(TicketContext ticket) {
        return parser.parseTriage(call(triagePrompt, ticketBlock(ticket), TRIAGE_SCHEMA));
    }

    @Override
    public ResolutionResult resolve(TicketContext ticket, List<RetrievedChunk> evidence) {
        return parser.parseResolution(call(resolutionPrompt, ticketBlock(ticket) + evidenceBlock(evidence),
                RESOLUTION_SCHEMA), evidence.size());
    }

    @Override
    public AnswerResult answer(String question, List<RetrievedChunk> evidence) {
        String user = "<question>\n" + sanitizer.clean(question) + "\n</question>\n" + evidenceBlock(evidence);
        return parser.parseAnswer(call(knowledgePrompt, user, ANSWER_SCHEMA), evidence.size());
    }

    /**
     * Uses ready-made messages instead of ChatClient's template methods: ticket text may contain
     * braces (JSON, code), which the template engine would try to interpret.
     */
    private String call(String system, String user, Map<String, Object> schema) {
        Prompt prompt = new Prompt(List.of(new SystemMessage(system), new UserMessage(user)),
                OllamaChatOptions.builder().format(schema).build());
        return chatClient.prompt(prompt).call().content();
    }

    private String ticketBlock(TicketContext ticket) {
        return "<ticket>\nTitle: %s\nDescription: %s\n</ticket>\n"
                .formatted(sanitizer.clean(ticket.title()), sanitizer.clean(ticket.description()));
    }

    private String evidenceBlock(List<RetrievedChunk> evidence) {
        if (evidence.isEmpty()) {
            return "No relevant internal documentation was found.\n";
        }
        StringBuilder block = new StringBuilder("Documentation excerpts:\n");
        for (int i = 0; i < evidence.size(); i++) {
            RetrievedChunk chunk = evidence.get(i);
            block.append("<excerpt number=\"").append(i + 1).append("\">\n")
                    .append(chunk.documentTitle()).append(" - ").append(chunk.heading()).append('\n')
                    .append(sanitizer.clean(chunk.content())).append("\n</excerpt>\n");
        }
        return block.toString();
    }

    private static Map<String, Object> schema(Class<?> type) {
        return new BeanOutputConverter<>(type).getJsonSchemaMap();
    }

    private static String read(Resource resource) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
