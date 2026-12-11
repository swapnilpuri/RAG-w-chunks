package com.rag.learning.demorag.service;

import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Renders the system prompt (Batch 2B, DEF-018, AC-M1.3-04). The template has exactly one literal
 * {@value #PLACEHOLDER}; it is replaced verbatim, without a template engine, so characters such as
 * {@code $}, {@code <}, {@code {}} in documents or queries are never interpreted, and the former stray
 * {@code $} before the context is gone. Line endings are normalized to LF when the template is loaded, so
 * the rendered prompt is byte-identical across platforms and runs. A template without exactly one
 * placeholder stops startup.
 */
@Component
public class PromptRenderer {

    public static final String PLACEHOLDER = "{context}";

    private final String template;

    @org.springframework.beans.factory.annotation.Autowired
    public PromptRenderer(@Value("classpath:/rag/system-prompt.txt") Resource resource) throws IOException {
        this(resource.getContentAsString(StandardCharsets.UTF_8));
    }

    PromptRenderer(String rawTemplate) {
        String normalized = rawTemplate.replace("\r\n", "\n").replace('\r', '\n');
        int first = normalized.indexOf(PLACEHOLDER);
        if (first < 0 || normalized.indexOf(PLACEHOLDER, first + 1) >= 0) {
            throw new IllegalStateException("the system prompt template must contain exactly one " + PLACEHOLDER);
        }
        this.template = normalized;
    }

    /** Characters of the system prompt besides the context: the instructions and delimiters (REV-B2B-04). */
    public int instructionChars() {
        return template.length() - PLACEHOLDER.length();
    }

    /** The system prompt text for a context. */
    public String systemText(String context) {
        int at = template.indexOf(PLACEHOLDER);
        return template.substring(0, at) + context + template.substring(at + PLACEHOLDER.length());
    }

    /** System message (instructions and context) followed by the user's query as a separate message. */
    public Prompt render(String context, String query) {
        return new Prompt(List.of(new SystemMessage(systemText(context)), new UserMessage(query)));
    }
}
