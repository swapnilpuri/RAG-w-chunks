package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.access.AccessScopeResolver;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.api.RagCitation;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.RetrievalScope;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Citation resolution (M3.1, AC-M3.1-04; WF-015 evidence drawer): a source's {@code chunkId} resolves to the
 * stored chunk, its span and its text, within the caller's access scope (ADR-0007). A chunk outside the scope, a
 * missing one and one of an unpublished document are the same 404, so the endpoint reveals nothing beyond the
 * scope (THREAT_MODEL T-12).
 */
@RestController
@RequestMapping("/api/rag/v1/citations")
public class CitationController {

    /** A chunk id is at most 200 characters without control characters (ids are TEXT; new ones are UUIDs). */
    static final Pattern CHUNK_ID = Pattern.compile("^[^\\p{Cntrl}]{1,200}$");

    private final ChunkRetrievalService retrieval;
    private final AccessScopeResolver scopes;

    public CitationController(ChunkRetrievalService retrieval, AccessScopeResolver scopes) {
        this.retrieval = retrieval;
        this.scopes = scopes;
    }

    @GetMapping("/{chunkId}")
    public RagCitation citation(@PathVariable String chunkId, HttpServletRequest request) {
        if (!CHUNK_ID.matcher(chunkId).matches()) {
            throw new RagPipelineException(RagErrorCode.NOT_FOUND, "No such citation.");
        }
        try {
            RetrievalScope scope = scopes.resolve(Subjects.of(request), List.of());
            ChunkResult chunk = retrieval.findCitable(chunkId, scope)
                    .orElseThrow(() -> new RagPipelineException(RagErrorCode.NOT_FOUND, "No such citation."));
            return new RagCitation(chunk.getId(), chunk.getDocumentId(), chunk.getFilename(), chunk.getFileType(),
                    chunk.getChunkIndex(), chunk.getKnowledgeBaseId(), chunk.getEmbeddingProfileId(),
                    chunk.getSourceStart(), chunk.getSourceEnd(), RagController.spanStatus(chunk).name(),
                    chunk.getContent());
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }
}
