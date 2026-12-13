package com.rag.learning.demorag.admin;

import com.rag.learning.core.scope.KnowledgeBaseId;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.audit.AuditEvent;
import com.rag.learning.demorag.audit.AuditLog;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Role, knowledge-base grant and document-ACL changes (ADR-0007 §6, FR-ADM; THREAT_MODEL T-07, T-18). Each change
 * and its audit entry are written in one transaction, so there is never a change without its entry. Roles and
 * grants are read per request ({@link com.rag.learning.demorag.access.PrincipalResolver}, the scope resolver),
 * so a change applies to the next request without any cache. The caller has been authorized as ADMIN.
 */
@Service
public class AdminService {

    /** A change request: the actor and its request ids. */
    public record Actor(String subject, String correlationId, String traceId) {
    }

    /** The result of a change: whether a row was added or removed (false: it already was or was not there). */
    public record Change(String action, String target, boolean changed) {
    }

    static final String GRANT_ROLE_SQL = "INSERT INTO rag_principal_role (subject, role, granted_by) VALUES (?, ?, ?) "
            + "ON CONFLICT DO NOTHING";
    static final String REVOKE_ROLE_SQL = "DELETE FROM rag_principal_role WHERE subject = ? AND role = ?";
    static final String GRANT_KB_SQL = "INSERT INTO kb_grant (kb_id, subject, permission, granted_by) VALUES (?, ?, ?, ?) "
            + "ON CONFLICT DO NOTHING";
    static final String REVOKE_KB_SQL = "DELETE FROM kb_grant WHERE kb_id = ? AND subject = ? AND permission = ?";
    static final String ADD_ACL_SQL = "INSERT INTO document_acl (document_id, subject, granted_by) VALUES (?, ?, ?) "
            + "ON CONFLICT DO NOTHING";
    static final String REMOVE_ACL_SQL = "DELETE FROM document_acl WHERE document_id = ? AND subject = ?";
    static final String ROLES_SQL = "SELECT role FROM rag_principal_role WHERE subject = ? ORDER BY role";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final AuditLog audit;

    public AdminService(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, AuditLog audit) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.audit = audit;
    }

    public static Role role(String value) {
        try {
            return Role.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Unknown role.");
        }
    }

    static String subject(String value) {
        if (!Subjects.isValid(value)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Invalid subject.");
        }
        return value;
    }

    public List<String> assignedRoles(String subject) {
        return database(() -> jdbc.queryForList(ROLES_SQL, String.class, subject(subject)));
    }

    public Change setRole(Actor actor, String subject, String role, boolean present) {
        String s = subject(subject);
        Role r = role(role);
        if (r == Role.READER) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "READER is implicit and cannot be changed.");
        }
        String target = "principal:" + s + "/role:" + r.name();
        return change(actor, present ? "ROLE_GRANTED" : "ROLE_REVOKED", target, Map.of("subject", s, "role", r.name()),
                () -> present ? jdbc.update(GRANT_ROLE_SQL, s, r.name(), actor.subject()) : jdbc.update(REVOKE_ROLE_SQL, s, r.name()));
    }

    public Change setKnowledgeBaseGrant(Actor actor, String kbId, String subject, String permission, boolean present) {
        if (!KnowledgeBaseId.isValid(kbId)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Invalid knowledge-base id.");
        }
        String s = subject(subject);
        String p = permission == null ? "" : permission.toUpperCase(Locale.ROOT);
        if (!p.equals("READ") && !p.equals("WRITE")) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The permission is READ or WRITE.");
        }
        String target = "kb:" + kbId + "/subject:" + s + "/permission:" + p;
        return change(actor, present ? "KB_GRANT_ADDED" : "KB_GRANT_REMOVED", target,
                Map.of("kbId", kbId, "subject", s, "permission", p),
                () -> present ? jdbc.update(GRANT_KB_SQL, kbId, s, p, actor.subject()) : jdbc.update(REVOKE_KB_SQL, kbId, s, p));
    }

    public Change setDocumentAcl(Actor actor, String documentId, String subject, boolean present) {
        if (documentId == null || documentId.isBlank() || documentId.length() > 200) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Invalid document id.");
        }
        String s = "nobody".equals(subject) ? subject : subject(subject);
        String target = "document:" + documentId + "/subject:" + s;
        return change(actor, present ? "DOCUMENT_ACL_ADDED" : "DOCUMENT_ACL_REMOVED", target,
                Map.of("documentId", documentId, "subject", s),
                () -> present ? jdbc.update(ADD_ACL_SQL, documentId, s, actor.subject()) : jdbc.update(REMOVE_ACL_SQL, documentId, s));
    }

    /** Records a refused admin call in its own transaction (T-07: denials are audited too). Never throws. */
    public void denied(Actor actor, String action, String target) {
        try {
            audit.record(new AuditEvent(actor.subject(), action, target, AuditEvent.Outcome.DENIED, actor.correlationId(),
                    actor.traceId(), Map.of()));
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(AdminService.class).warn("Admin denial for {} not audited ({})",
                    actor.subject(), e.getClass().getSimpleName());
        }
    }

    private interface Update {
        int run();
    }

    private Change change(Actor actor, String action, String target, Map<String, Object> details, Update update) {
        try {
            return tx.execute(status -> {
                boolean changed = update.run() > 0;
                Map<String, Object> d = new LinkedHashMap<>(details);
                d.put("changed", changed);
                audit.record(new AuditEvent(actor.subject(), action, target, AuditEvent.Outcome.SUCCEEDED,
                        actor.correlationId(), actor.traceId(), d));
                return new Change(action, target, changed);
            });
        } catch (DataIntegrityViolationException e) {
            boolean missing = "23503".equals(sqlState(e)); // foreign key: no such knowledge base or document
            RagPipelineException refused = missing
                    ? new RagPipelineException(RagErrorCode.NOT_FOUND, "No such knowledge base or document.")
                    : new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The change is not valid.");
            Map<String, Object> d = new LinkedHashMap<>(details);
            d.put("reason", missing ? "NOT_FOUND" : "INVALID");
            failed(actor, action, target, d);
            throw refused;
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException | TransientDataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    private void failed(Actor actor, String action, String target, Map<String, Object> details) {
        try {
            audit.record(new AuditEvent(actor.subject(), action, target, AuditEvent.Outcome.FAILED, actor.correlationId(),
                    actor.traceId(), details));
        } catch (RuntimeException ignored) {
            // the refusal itself is returned; a failed audit of a failed change must not hide it
        }
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    private <T> T database(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException | TransientDataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.INTERNAL_ERROR, "The request failed.", e);
        }
    }
}
