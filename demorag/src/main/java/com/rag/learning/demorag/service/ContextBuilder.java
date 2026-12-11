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
 * The context never exceeds its capacity (REV-B2B-09): {@code rag.prompt.max-context-tokens}, or the smaller
 * capacity left by the end-to-end prompt budget ({@link PromptAssembler}). Capacity is counted in characters
 * ({@code 4 x tokens}), so {@code ceil(chars / 4)} of every part stays within its token budget. If not even
 * the best match fits, its text is cut (at a code-point boundary) to the capacity and marked, so the answer
 * still rests on the best evidence. Every path respects the capacity, source header and truncation marker
 * included: when not even the best match's header, at least one character of its text and the marker fit,
 * the context is empty and {@link Context#evidenceDoesNotFit()} is set (the caller then returns a classified
 * outcome without a model call).
 *
 * <p>Source headers show at most {@value #MAX_HEADER_FILENAME_CHARS} characters of the filename (cut at a
 * code-point boundary and marked with {@value #FILENAME_ELLIPSIS}); control characters in a filename are
 * shown as spaces, so a filename can never start a new line in the prompt. The API's {@code sources} list
 * still carries the full filename. Token counts are the {@code ceil(chars / 4)} heuristic, not a provider
 * tokenizer (approved temporary limitation, M6.2).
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

    /**
     * The context text, the admitted items in order, its estimated tokens, what the budget left out, whether
     * the best match was truncated, and whether no evidence fitted at all.
     */
    public record Context(String text, List<Item> items, int estimatedTokens, int omittedMatches, int omittedAdjacent,
                          boolean truncated, boolean evidenceDoesNotFit) {
    }

    static final String SEPARATOR = "\n\n";
    static final String TRUNCATION_MARK = " [...]";
    /** Longest filename shown in a source header (the maximum stored filename is 500 characters). */
    public static final int MAX_HEADER_FILENAME_CHARS = 120;
    static final String FILENAME_ELLIPSIS = "\u2026";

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

    /** Builds the context within {@code rag.prompt.max-context-tokens}. */
    public Context build(List<ChunkResult> matched, List<ChunkResult> adjacent) {
        return build(matched, adjacent, Integer.MAX_VALUE);
    }

    /** The configured context budget in characters ({@code 4 x max-context-tokens}). */
    public int maxCapacityChars() {
        return (int) Math.min(Integer.MAX_VALUE, 4L * maxTokens);
    }

    /**
     * Builds the context within {@code capacityChars} characters, never more than the configured context
     * budget. A capacity of zero or less admits nothing.
     */
    public Context build(List<ChunkResult> matched, List<ChunkResult> adjacent, int capacityChars) {
        int capacity = Math.max(0, Math.min(capacityChars, maxCapacityChars()));
        List<Item> items = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int omittedMatches = 0;
        boolean truncated = false;
        for (int i = 0; i < matched.size(); i++) {
            ChunkResult chunk = matched.get(i);
            String block = block(items.size() + 1, Kind.MATCH, i + 1, chunk, chunk.getContent());
            if (fits(text, block, capacity)) {
                append(text, block);
                items.add(new Item(items.size() + 1, Kind.MATCH, i + 1, chunk));
            } else if (items.isEmpty()) {
                String truncatedBlock = truncatedBlock(chunk, capacity);
                if (truncatedBlock == null) {
                    return new Context("", List.of(), 0, matched.size(), orderAdjacent(matched, adjacent).size(),
                            false, true);
                }
                append(text, truncatedBlock);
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
                if (!fits(text, block, capacity)) {
                    omittedAdjacent = ordered.size() - i;
                    break;
                }
                append(text, block);
                items.add(new Item(items.size() + 1, Kind.ADJACENT, null, chunk));
            }
        }
        if (text.length() > capacity) {
            throw new IllegalStateException("context of " + text.length() + " chars exceeds its capacity of " + capacity);
        }
        return new Context(text.toString(), List.copyOf(items), estimateTokens(text.toString()), omittedMatches,
                omittedAdjacent, truncated, false);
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
        return "[" + position + "] Source: " + displayName(chunk.getFilename()) + " (chunk " + chunk.getChunkIndex() + ", "
                + role + ")";
    }

    /** The filename as shown in a header: control characters as spaces, at most MAX_HEADER_FILENAME_CHARS. */
    static String displayName(String filename) {
        if (filename == null) {
            return "(unnamed)";
        }
        StringBuilder sb = new StringBuilder(Math.min(filename.length(), MAX_HEADER_FILENAME_CHARS + 1));
        for (int i = 0; i < filename.length(); i++) {
            char c = filename.charAt(i);
            sb.append(Character.isISOControl(c) || c == '\u2028' || c == '\u2029' ? ' ' : c);
        }
        if (sb.length() <= MAX_HEADER_FILENAME_CHARS) {
            return sb.toString();
        }
        int end = MAX_HEADER_FILENAME_CHARS - FILENAME_ELLIPSIS.length();
        if (Character.isHighSurrogate(sb.charAt(end - 1)) && Character.isLowSurrogate(sb.charAt(end))) {
            end--;
        }
        return sb.substring(0, end) + FILENAME_ELLIPSIS;
    }

    private static String block(int position, Kind kind, Integer rank, ChunkResult chunk, String content) {
        return header(position, kind, rank, chunk) + "\n" + content;
    }

    private static boolean fits(StringBuilder text, String block, int capacity) {
        long length = (long) text.length() + (text.isEmpty() ? 0 : SEPARATOR.length()) + block.length();
        return length <= capacity;
    }

    private static void append(StringBuilder text, String block) {
        if (!text.isEmpty()) {
            text.append(SEPARATOR);
        }
        text.append(block);
    }

    /**
     * The best match cut to the capacity: header, at least one code point of its text, the marker. Null when
     * not even that fits (the header alone, or header and marker, exceed the capacity).
     */
    private static String truncatedBlock(ChunkResult chunk, int capacity) {
        String head = header(1, Kind.MATCH, 1, chunk) + "\n";
        String content = chunk.getContent() == null ? "" : chunk.getContent();
        long room = (long) capacity - head.length() - TRUNCATION_MARK.length();
        int end = (int) Math.max(0, Math.min(room, content.length()));
        if (end > 0 && end < content.length() && Character.isHighSurrogate(content.charAt(end - 1))) {
            end--;
        }
        if (end == 0) {
            return null;
        }
        return head + content.substring(0, end) + TRUNCATION_MARK;
    }
}
