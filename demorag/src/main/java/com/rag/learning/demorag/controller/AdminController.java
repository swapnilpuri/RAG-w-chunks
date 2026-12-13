package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.access.PrincipalResolver;
import com.rag.learning.demorag.access.RagPrincipal;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.admin.AdminService;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.audit.AuditLog;
import com.rag.learning.demorag.config.CorrelationIdFilter;
import com.rag.learning.demorag.trace.TraceContextFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The admin API (ADR-0007 §6, WF-023 access administration; THREAT_MODEL T-07, T-17, T-18). Every endpoint
 * requires the ADMIN role, checked on each request from the database (no cache), so a revocation applies to the
 * next request. A refused call is a 403 FORBIDDEN and is audited as DENIED; every change is audited with the
 * actor, the target and the request's correlation and trace ids. PUT adds and DELETE removes; both are
 * idempotent and report whether anything changed.
 */
@RestController
@RequestMapping("/api/rag/v1/admin")
public class AdminController {

    static final int MAX_LIMIT = 100;

    private final AdminService admin;
    private final PrincipalResolver principals;
    private final AuditLog audit;

    public AdminController(AdminService admin, PrincipalResolver principals, AuditLog audit) {
        this.admin = admin;
        this.principals = principals;
        this.audit = audit;
    }

    /** The actor, after checking that it is an ADMIN; otherwise audits the denial and refuses. */
    private AdminService.Actor authorize(HttpServletRequest request, String action, String target) {
        AdminService.Actor actor = new AdminService.Actor(Subjects.of(request), CorrelationIdFilter.of(request),
                TraceContextFilter.of(request).traceId());
        RagPrincipal principal;
        try {
            principal = principals.resolve(actor.subject());
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
        if (!principal.has(Role.ADMIN)) {
            admin.denied(actor, action, target);
            throw new RagPipelineException(RagErrorCode.FORBIDDEN, "The operation requires the ADMIN role.");
        }
        return actor;
    }

    private static Map<String, Object> result(AdminService.Change change) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("action", change.action());
        body.put("target", change.target());
        body.put("changed", change.changed());
        return body;
    }

    @GetMapping("/principals/{subject}/roles")
    public Map<String, Object> roles(@PathVariable String subject, HttpServletRequest request) {
        authorize(request, "ROLES_READ", "principal:" + subject);
        List<String> assigned = admin.assignedRoles(subject);
        EnumSet<Role> effective = EnumSet.copyOf(principals.resolve(subject).roles());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("subject", subject);
        body.put("assignedRoles", assigned);
        body.put("effectiveRoles", effective.stream().map(Enum::name).toList());
        return body;
    }

    @PutMapping("/principals/{subject}/roles/{role}")
    public Map<String, Object> grantRole(@PathVariable String subject, @PathVariable String role, HttpServletRequest request) {
        return result(admin.setRole(authorize(request, "ROLE_GRANTED", "principal:" + subject + "/role:" + role),
                subject, role, true));
    }

    @DeleteMapping("/principals/{subject}/roles/{role}")
    public Map<String, Object> revokeRole(@PathVariable String subject, @PathVariable String role, HttpServletRequest request) {
        return result(admin.setRole(authorize(request, "ROLE_REVOKED", "principal:" + subject + "/role:" + role),
                subject, role, false));
    }

    @PutMapping("/knowledge-bases/{kbId}/grants/{subject}/{permission}")
    public Map<String, Object> grantKnowledgeBase(@PathVariable String kbId, @PathVariable String subject,
                                                  @PathVariable String permission, HttpServletRequest request) {
        String target = "kb:" + kbId + "/subject:" + subject + "/permission:" + permission;
        return result(admin.setKnowledgeBaseGrant(authorize(request, "KB_GRANT_ADDED", target), kbId, subject, permission, true));
    }

    @DeleteMapping("/knowledge-bases/{kbId}/grants/{subject}/{permission}")
    public Map<String, Object> revokeKnowledgeBase(@PathVariable String kbId, @PathVariable String subject,
                                                   @PathVariable String permission, HttpServletRequest request) {
        String target = "kb:" + kbId + "/subject:" + subject + "/permission:" + permission;
        return result(admin.setKnowledgeBaseGrant(authorize(request, "KB_GRANT_REMOVED", target), kbId, subject, permission, false));
    }

    @PutMapping("/documents/{documentId}/acl/{subject}")
    public Map<String, Object> addDocumentAcl(@PathVariable String documentId, @PathVariable String subject,
                                              HttpServletRequest request) {
        String target = "document:" + documentId + "/subject:" + subject;
        return result(admin.setDocumentAcl(authorize(request, "DOCUMENT_ACL_ADDED", target), documentId, subject, true));
    }

    @DeleteMapping("/documents/{documentId}/acl/{subject}")
    public Map<String, Object> removeDocumentAcl(@PathVariable String documentId, @PathVariable String subject,
                                                 HttpServletRequest request) {
        String target = "document:" + documentId + "/subject:" + subject;
        return result(admin.setDocumentAcl(authorize(request, "DOCUMENT_ACL_REMOVED", target), documentId, subject, false));
    }

    /** The audit log, newest first; {@code before} (ISO instant) pages backwards. */
    @GetMapping("/audit")
    public Map<String, Object> audit(@RequestParam(value = "limit", defaultValue = "50") int limit,
                                     @RequestParam(value = "before", required = false) String before,
                                     HttpServletRequest request) {
        authorize(request, "AUDIT_READ", "audit");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "limit must be between 1 and " + MAX_LIMIT + ".");
        }
        if (before != null) {
            try {
                Instant.parse(before);
            } catch (DateTimeParseException e) {
                throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "before must be an ISO-8601 instant.");
            }
        }
        try {
            List<Map<String, Object>> items = audit.list(limit, before).stream().map(AdminController::auditItem).toList();
            return Map.of("items", items);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    private static Map<String, Object> auditItem(Map<String, Object> row) {
        Map<String, Object> item = new LinkedHashMap<>();
        for (String column : List.of("id", "occurred_at", "subject", "action", "target", "outcome", "correlation_id",
                "trace_id", "details")) {
            Object value = row.get(column);
            if (value instanceof java.sql.Timestamp ts) {
                value = ts.toInstant().toString();
            }
            StringBuilder key = new StringBuilder();
            boolean upper = false;
            for (char c : column.toCharArray()) {
                if (c == '_') {
                    upper = true;
                } else {
                    key.append(upper ? Character.toUpperCase(c) : c);
                    upper = false;
                }
            }
            item.put(key.toString(), value);
        }
        return item;
    }
}
