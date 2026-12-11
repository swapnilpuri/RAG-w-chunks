package com.learning.rag.service;

import com.learning.rag.ingestion.IngestionResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.File;

/**
 * Former in-memory ingestion path (Batch 2B). It used to extract the whole document, check the filename
 * for duplicates and call the embedding provider inside one database transaction; that path violated
 * HD-05 and the transaction rules (DEF-005..DEF-008). It is kept as an API and now runs the same pipeline
 * as the file route.
 */
@Service
@RequiredArgsConstructor
public class IngestionService {

    private final StreamingIngestionService streamingIngestionService;

    public IngestionResult ingestDocument(File file, String filename, String fileType) {
        return streamingIngestionService.ingestDocumentStreaming(file, filename, fileType);
    }
}
