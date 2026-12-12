package com.rag.learning.demorag.trace;

import com.rag.learning.core.registry.ContentAddressedId;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What of a trace is stored, per capture mode (ADR-0006 §4, NFR-PRV-003, THREAT_MODEL T-13). The step details
 * the pipeline records hold ids, scores, counts and decisions only; NONE drops them too.
 */
public final class TraceRedactor {

    private TraceRedactor() {
    }

    public static Map<String, Object> request(ExecutionTrace trace, TraceCapture capture) {
        Map<String, Object> request = new LinkedHashMap<>();
        if (capture == TraceCapture.NONE) {
            return request;
        }
        request.put("knowledgeBaseIds", trace.knowledgeBaseIds());
        if (capture == TraceCapture.FULL) {
            request.put("query", trace.query());
        } else {
            putDigest(request, "query", trace.query());
        }
        return request;
    }

    public static Map<String, Object> response(ExecutionTrace trace, TraceCapture capture) {
        Map<String, Object> response = new LinkedHashMap<>();
        if (capture == TraceCapture.NONE) {
            return response;
        }
        response.put("sourceChunkIds", trace.sourceChunkIds());
        if (capture == TraceCapture.FULL) {
            response.put("answer", trace.answer());
        } else {
            putDigest(response, "answer", trace.answer());
        }
        return response;
    }

    public static Map<String, Object> stepDetail(TraceRecorder.Step step, TraceCapture capture) {
        return capture == TraceCapture.NONE ? Map.of() : step.detail();
    }

    private static void putDigest(Map<String, Object> target, String field, String text) {
        if (text == null) {
            return;
        }
        target.put(field + "Length", text.length());
        target.put(field + "Sha256", ContentAddressedId.sha256(text));
    }
}
