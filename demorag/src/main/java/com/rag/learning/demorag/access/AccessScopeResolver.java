package com.rag.learning.demorag.access;

import com.rag.learning.demorag.service.RetrievalScope;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The retrieval scope of a request (ADR-0007 §4, NFR-DAC-001): the subject's readable knowledge bases, narrowed
 * to the requested ones when a request names any. Requested knowledge bases that do not exist or are not
 * readable are dropped silently, so a response never reveals whether a knowledge base exists (T-10). An empty
 * result is a valid scope: retrieval then finds nothing and the request abstains.
 */
@Component
public class AccessScopeResolver {

    private final AccessDirectory directory;

    public AccessScopeResolver(AccessDirectory directory) {
        this.directory = directory;
    }

    public RetrievalScope resolve(String subject, List<String> requested) {
        String effective = Subjects.isValid(subject) ? subject : Subjects.ANONYMOUS;
        List<String> readable = directory.readableKnowledgeBases(effective);
        List<String> scope;
        if (requested == null || requested.isEmpty()) {
            scope = readable;
        } else {
            scope = new ArrayList<>();
            for (String kb : requested) {
                if (readable.contains(kb) && !scope.contains(kb)) {
                    scope.add(kb);
                }
            }
        }
        // The document-ACL check matches the subject; anonymous never appears in an ACL written by the admin API.
        return new RetrievalScope(scope, effective);
    }
}
