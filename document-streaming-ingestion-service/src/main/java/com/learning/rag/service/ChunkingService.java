package com.learning.rag.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory chunking API (Batch 2B, DEF-005..DEF-007). {@link #chunkText(String)} no longer has its own
 * algorithm: it returns exactly the chunks {@link StreamingChunkingService} produces for the canonical form
 * ({@link CanonicalText}) of the text, so both paths share one boundary, overlap and reconstruction
 * contract. Chunks are exact (untrimmed) slices of the canonical text.
 */
@Service
@Slf4j
public class ChunkingService {

    private final StreamingChunkingService chunker;

    /** Default settings (tests and standalone use). */
    public ChunkingService() {
        this(new StreamingChunkingService());
    }

    @Autowired
    public ChunkingService(StreamingChunkingService chunker) {
        this.chunker = chunker;
    }

    /**
     * Splits the canonical form of {@code text} into overlapping chunks; empty for null, empty or
     * whitespace-only text.
     */
    public List<String> chunkText(String text) {
        if (text == null || text.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> chunks = new ArrayList<>();
        try {
            chunker.streamChunks(new StringReader(CanonicalText.of(text)), chunks::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        log.debug("Split text into {} chunks", chunks.size());
        return chunks;
    }

    /**
     * Estimated token count: the {@code chars / 4} heuristic of {@link StreamingChunkingService#estimateTokenCount(String)}
     */
    public int estimateTokenCount(String text) {
        return chunker.estimateTokenCount(text);
    }
    
    /**
     * Chunk text using paragraph-based strategy (alternative method)
     */
    public List<String> chunkByParagraphs(String text, int maxChunkSize) {
        List<String> chunks = new ArrayList<>();
        String[] paragraphs = text.split("\n\n+");
        
        StringBuilder currentChunk = new StringBuilder();
        
        for (String paragraph : paragraphs) {
            paragraph = paragraph.trim();
            if (paragraph.isEmpty()) continue;
            
            // If adding this paragraph exceeds max size, start new chunk
            if (currentChunk.length() + paragraph.length() > maxChunkSize && currentChunk.length() > 0) {
                chunks.add(currentChunk.toString().trim());
                currentChunk = new StringBuilder();
            }
            
            if (currentChunk.length() > 0) {
                currentChunk.append("\n\n");
            }
            currentChunk.append(paragraph);
            
            // If single paragraph is too large, split it
            if (currentChunk.length() > maxChunkSize) {
                chunks.add(currentChunk.toString().trim());
                currentChunk = new StringBuilder();
            }
        }
        
        // Add remaining text
        if (currentChunk.length() > 0) {
            chunks.add(currentChunk.toString().trim());
        }
        
        return chunks;
    }
}
