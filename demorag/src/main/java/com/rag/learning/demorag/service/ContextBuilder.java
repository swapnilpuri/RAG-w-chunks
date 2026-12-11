package com.rag.learning.demorag.service;

import com.rag.learning.demorag.config.PromptProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The single, deterministic context builder of both RAG strategies (Batch 2B: DEF-015, DEF-016,
 * AC-M1.3-03, AC-M1.3-04).
 *
 * <ol>
 *   <li>Matched chunks are admitted first, in rank order (best first), while they fit the token budget; the
 *       first one that does not fit ends admission of matches (a lower-ranked match never takes the place
 *       of a higher-ranked one).</li>
 *   <li>Adjacent chunks are admitted only after every match was admitted, ordered by the rank of the first
 *       match of their document, then by chunk index, while they fit. They can never displace a match.</li>
 *   <li>The context lists the admitted items in that order, each with a numbered source header. The text
 *       depends only on the inputs (no map iteration order, no clock).</li>
 * </ol>
 * The estimated tokens of the context never exceed {@code rag.prompt.max-context-tokens}. If not even the
 * best match fits, its text is cut (at a code-point boundary) to the budget and marked, so the answer still
 * rests on the best evidence.
 */
@Component
public class ContextBuilder {

    public enum Kind {
        MATCH,
        ADJACENT
    }

    /** An admitted chunk: its position in the context, kind and (for a match) its retrieval rank. */
    public record Item(int position, Kind kind, Integer rank, ChunkResult chunk) {
    }

    /** The context text, the admitted items in order, its estimated tokens and what the budget left out. */
    public record Context(String text, List<Item> items, int estimatedTokens, int omittedMatches, int omittedAdjacent,
                          boolean truncated) {
    }

    static final String SEPARATOR = "\n\n";
    static final String TRUNCATION_MARK = " [...]";

    private final int maxTokens;

    @org.springframework.beans.factory.annotation.Autowired
    public ContextBuilder(PromptProperties properties) {
        this(properties.getMaxContextTokens());
    }

    ContextBuilder(int maxTokens) {
        this.maxTokens = maxTokens;
    }

    /** Estimated tokens of a text: {@code ceil(chars / 4)} (a heuristic, not a model tokenizer). */
    public static int estimateTokens(String text) {
        return (text.length() + 3) / 4;
    }

    public Context build(List<ChunkResult> matched, List<ChunkResult> adjacent) {
        List<Item> items = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int omittedMatches = 0;
        boolean truncated = false;
        for (int i = 0; i < matched.size(); i++) {
            ChunkResult chunk = matched.get(i);
            String block = block(items.size() + 1, Kind.MATCH, i + 1, chunk, chunk.getContent());
            if (fits(text, block)) {
                append(text, block);
                items.add(new Item(items.size() + 1, Kind.MATCH, i + 1, chunk));
            } else if (items.isEmpty()) {
                append(text, truncatedBlock(chunk));
                items.add(new Item(1, Kind.MATCH, 1, chunk));
                truncated = true;
                omittedMatches = matched.size() - 1;
                break;
            } else {
                omittedMatches = matched.size() - i;
                break;
            }
        }
        int omittedAdjacent = 0;
        List<ChunkResult> ordered = orderAdjacent(matched, adjacent);
        if (omittedMatches > 0 || truncated) {
            omittedAdjacent = ordered.size();
        } else {
            for (int i = 0; i < ordered.size(); i++) {
                ChunkResult chunk = ordered.get(i);
                String block = block(items.size() + 1, Kind.ADJACENT, null, chunk, chunk.getContent());
                if (!fits(text, block)) {
                    omittedAdjacent = ordered.size() - i;
                    break;
                }
                append(text, block);
                items.add(new Item(items.size() + 1, Kind.ADJACENT, null, chunk));
            }
        }
        return new Context(text.toString(), List.copyOf(items), estimateTokens(text.toString()), omittedMatches,
                omittedAdjacent, truncated);
    }

    /** Adjacent chunks by the rank of their document's first match, then chunk index; duplicates and matches dropped. */
    static List<ChunkResult> orderAdjacent(List<ChunkResult> matched, List<ChunkResult> adjacent) {
        Map<String, Integer> documentRank = new HashMap<>();
        Set<String> matchKeys = new LinkedHashSet<>();
        for (int i = 0; i < matched.size(); i++) {
            documentRank.putIfAbsent(matched.get(i).getDocumentId(), i);
            matchKeys.add(key(matched.get(i)));
        }
        Set<String> seen = new LinkedHashSet<>(matchKeys);
        List<ChunkResult> ordered = new ArrayList<>();
        for (ChunkResult chunk : adjacent) {
            if (documentRank.containsKey(chunk.getDocumentId()) && seen.add(key(chunk))) {
                ordered.add(chunk);
            }
        }
        ordered.sort((a, b) -> {
            int byRank = Integer.compare(documentRank.get(a.getDocumentId()), documentRank.get(b.getDocumentId()));
            return byRank != 0 ? byRank : Integer.compare(a.getChunkIndex(), b.getChunkIndex());
        });
        return ordered;
    }

    private static String key(ChunkResult chunk) {
        return chunk.getDocumentId() + '\u0000' + chunk.getChunkIndex();
    }

    static String header(int position, Kind kind, Integer rank, ChunkResult chunk) {
        String role = kind == Kind.MATCH ? "match " + rank : "adjacent";
        return "[" + position + "] Source: " + chunk.getFilename() + " (chunk " + chunk.getChunkIndex() + ", " + role + ")";
    }

    private static String block(int position, Kind kind, Integer rank, ChunkResult chunk, String content) {
        return header(position, kind, rank, chunk) + "\n" + content;
    }

    private boolean fits(StringBuilder text, String block) {
        int length = text.length() + (text.isEmpty() ? 0 : SEPARATOR.length()) + block.length();
        return (length + 3) / 4 <= maxTokens;
    }

    private static void append(StringBuilder text, String block) {
        if (!text.isEmpty()) {
            text.append(SEPARATOR);
        }
        text.append(block);
    }

    private String truncatedBlock(ChunkResult chunk) {
        String head = header(1, Kind.MATCH, 1, chunk) + "\n";
        int room = Math.max(0, maxTokens * 4 - head.length() - TRUNCATION_MARK.length());
        String content = chunk.getContent();
        int end = Math.min(room, content.length());
        if (end > 0 && end < content.length() && Character.isHighSurrogate(content.charAt(end - 1))) {
            end--;
        }
        return head + content.substring(0, end) + TRUNCATION_MARK;
    }
}
