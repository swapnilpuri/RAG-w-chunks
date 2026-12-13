package com.rag.learning.db.conformance;

import com.rag.learning.db.conformance.SchemaConformanceChecker.ColumnSpec;
import com.rag.learning.db.conformance.SchemaConformanceChecker.ObjectSpec;
import com.rag.learning.db.contract.SchemaContract;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Expected catalog of the platform tables added by V4 (registry, provenance, traces, usage) and V5
 * (knowledge-base scope and access), as PostgreSQL 17 reports it after a fresh migration.
 *
 * <p>Generated from the catalog of a disposable database migrated to V5, then reviewed; keep it in step
 * with the migrations (FreshDatabaseMigrationIT fails on any difference).
 */
final class PlatformSchema {

    private PlatformSchema() {
    }

    /** Platform tables in creation order. */
    static final List<String> TABLES = List.of("rag_config_version", "rag_trace", "rag_trace_step", "rag_usage_ledger", "knowledge_base", "kb_grant", "document_acl", "rag_principal_role", "audit_event");

    static final Map<String, Map<String, ColumnSpec>> COLUMNS;
    static final Map<String, List<ObjectSpec>> CONSTRAINTS;
    static final Map<String, List<ObjectSpec>> CONSTRAINT_INDEXES;
    static final Map<String, List<ObjectSpec>> SECONDARY_INDEXES;
    /** Runtime privileges per table; a role not listed has no privilege on the table. */
    static final Map<String, Map<String, Set<String>>> PRIVILEGES;

    static {
        Map<String, Map<String, ColumnSpec>> columns = new LinkedHashMap<>();
        Map<String, List<ObjectSpec>> constraints = new LinkedHashMap<>();
        Map<String, List<ObjectSpec>> constraintIndexes = new LinkedHashMap<>();
        Map<String, List<ObjectSpec>> secondaryIndexes = new LinkedHashMap<>();
        Map<String, Map<String, Set<String>>> privileges = new LinkedHashMap<>();

        // rag_config_version
        Map<String, ColumnSpec> rag_config_versionColumns = new LinkedHashMap<>();
        rag_config_versionColumns.put("id", new ColumnSpec("character varying(100)", true, null));
        rag_config_versionColumns.put("kind", new ColumnSpec("character varying(20)", true, null));
        rag_config_versionColumns.put("name", new ColumnSpec("character varying(63)", true, null));
        rag_config_versionColumns.put("body", new ColumnSpec("text", true, null));
        rag_config_versionColumns.put("body_sha256", new ColumnSpec("character varying(64)", true, null));
        rag_config_versionColumns.put("content_key", new ColumnSpec("bigint", true, null));
        rag_config_versionColumns.put("created_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        columns.put("rag_config_version", java.util.Collections.unmodifiableMap(rag_config_versionColumns));
        constraints.put("rag_config_version", List.of(
                new ObjectSpec("rag_config_version_content_key_check",
                        "CHECK ((content_key = ((('x'::text || \"left\"((body_sha256)::text, 16)))::bit(64))::bigint))"),
                new ObjectSpec("rag_config_version_content_key_key",
                        "UNIQUE (content_key)"),
                new ObjectSpec("rag_config_version_id_check",
                        "CHECK (((id)::text = ((((lower((kind)::text) || ':'::text) || (name)::text) || ':'::text) || \"left\"((body_sha256)::text, 16))))"),
                new ObjectSpec("rag_config_version_kind_check",
                        "CHECK (((kind)::text = ANY ((ARRAY['EMBEDDING'::character varying, 'MODEL'::character varying, 'PROMPT'::character varying, 'STRATEGY'::character varying, 'PRICE'::character varying])::text[])))"),
                new ObjectSpec("rag_config_version_name_check",
                        "CHECK (((name)::text ~ '^[a-z0-9][a-z0-9-]{0,62}$'::text))"),
                new ObjectSpec("rag_config_version_pkey",
                        "PRIMARY KEY (id)"),
                new ObjectSpec("rag_config_version_sha_check",
                        "CHECK (((body_sha256)::text = encode(sha256(convert_to(body, 'UTF8'::name)), 'hex'::text)))")));
        constraintIndexes.put("rag_config_version", List.of(
                new ObjectSpec("rag_config_version_content_key_key",
                        "CREATE UNIQUE INDEX rag_config_version_content_key_key ON public.rag_config_version USING btree (content_key)"),

                new ObjectSpec("rag_config_version_pkey",
                        "CREATE UNIQUE INDEX rag_config_version_pkey ON public.rag_config_version USING btree (id)")));
        secondaryIndexes.put("rag_config_version", List.of(
                new ObjectSpec("rag_config_version_kind_name_idx",
                        "CREATE INDEX rag_config_version_kind_name_idx ON public.rag_config_version USING btree (kind, name, created_at)")));
        privileges.put("rag_config_version", Map.of(SchemaContract.ROLE_INGEST, Set.of("INSERT", "SELECT"), SchemaContract.ROLE_READER, Set.of("INSERT", "SELECT")));

        // rag_trace
        Map<String, ColumnSpec> rag_traceColumns = new LinkedHashMap<>();
        rag_traceColumns.put("trace_id", new ColumnSpec("character varying(32)", true, null));
        rag_traceColumns.put("correlation_id", new ColumnSpec("character varying(64)", false, null));
        rag_traceColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        rag_traceColumns.put("endpoint", new ColumnSpec("character varying(40)", true, null));
        rag_traceColumns.put("strategy_config_id", new ColumnSpec("character varying(100)", false, null));
        rag_traceColumns.put("embedding_profile_id", new ColumnSpec("character varying(100)", false, null));
        rag_traceColumns.put("model_config_id", new ColumnSpec("character varying(100)", false, null));
        rag_traceColumns.put("prompt_version_id", new ColumnSpec("character varying(100)", false, null));
        rag_traceColumns.put("status", new ColumnSpec("character varying(30)", true, null));
        rag_traceColumns.put("error_code", new ColumnSpec("character varying(40)", false, null));
        rag_traceColumns.put("capture", new ColumnSpec("character varying(10)", true, null));
        rag_traceColumns.put("started_at", new ColumnSpec("timestamp with time zone", true, null));
        rag_traceColumns.put("duration_ms", new ColumnSpec("integer", true, null));
        rag_traceColumns.put("input_tokens", new ColumnSpec("integer", false, null));
        rag_traceColumns.put("output_tokens", new ColumnSpec("integer", false, null));
        rag_traceColumns.put("cost", new ColumnSpec("numeric(14,6)", false, null));
        rag_traceColumns.put("price_version", new ColumnSpec("character varying(100)", false, null));
        rag_traceColumns.put("request", new ColumnSpec("jsonb", true, null));
        rag_traceColumns.put("response", new ColumnSpec("jsonb", true, null));
        columns.put("rag_trace", java.util.Collections.unmodifiableMap(rag_traceColumns));
        constraints.put("rag_trace", List.of(
                new ObjectSpec("rag_trace_capture_check",
                        "CHECK (((capture)::text = ANY ((ARRAY['NONE'::character varying, 'REDACTED'::character varying, 'FULL'::character varying])::text[])))"),
                new ObjectSpec("rag_trace_duration_check",
                        "CHECK ((duration_ms >= 0))"),
                new ObjectSpec("rag_trace_pkey",
                        "PRIMARY KEY (trace_id)"),
                new ObjectSpec("rag_trace_trace_id_check",
                        "CHECK (((trace_id)::text ~ '^[0-9a-f]{32}$'::text))")));
        constraintIndexes.put("rag_trace", List.of(
                new ObjectSpec("rag_trace_pkey",
                        "CREATE UNIQUE INDEX rag_trace_pkey ON public.rag_trace USING btree (trace_id)")));
        secondaryIndexes.put("rag_trace", List.of(
                new ObjectSpec("rag_trace_started_at_idx",
                        "CREATE INDEX rag_trace_started_at_idx ON public.rag_trace USING btree (started_at)"),

                new ObjectSpec("rag_trace_subject_idx",
                        "CREATE INDEX rag_trace_subject_idx ON public.rag_trace USING btree (subject, started_at)")));
        privileges.put("rag_trace", Map.of(SchemaContract.ROLE_READER, Set.of("INSERT", "SELECT")));

        // rag_trace_step
        Map<String, ColumnSpec> rag_trace_stepColumns = new LinkedHashMap<>();
        rag_trace_stepColumns.put("trace_id", new ColumnSpec("character varying(32)", true, null));
        rag_trace_stepColumns.put("step_index", new ColumnSpec("smallint", true, null));
        rag_trace_stepColumns.put("name", new ColumnSpec("character varying(40)", true, null));
        rag_trace_stepColumns.put("started_offset_ms", new ColumnSpec("integer", true, null));
        rag_trace_stepColumns.put("duration_ms", new ColumnSpec("integer", true, null));
        rag_trace_stepColumns.put("detail", new ColumnSpec("jsonb", true, null));
        columns.put("rag_trace_step", java.util.Collections.unmodifiableMap(rag_trace_stepColumns));
        constraints.put("rag_trace_step", List.of(
                new ObjectSpec("rag_trace_step_pkey",
                        "PRIMARY KEY (trace_id, step_index)"),
                new ObjectSpec("rag_trace_step_timing_check",
                        "CHECK (((started_offset_ms >= 0) AND (duration_ms >= 0)))"),
                new ObjectSpec("rag_trace_step_trace_fkey",
                        "FOREIGN KEY (trace_id) REFERENCES rag_trace(trace_id) ON DELETE CASCADE")));
        constraintIndexes.put("rag_trace_step", List.of(
                new ObjectSpec("rag_trace_step_pkey",
                        "CREATE UNIQUE INDEX rag_trace_step_pkey ON public.rag_trace_step USING btree (trace_id, step_index)")));
        secondaryIndexes.put("rag_trace_step", List.of());
        privileges.put("rag_trace_step", Map.of(SchemaContract.ROLE_READER, Set.of("INSERT", "SELECT")));

        // rag_usage_ledger
        Map<String, ColumnSpec> rag_usage_ledgerColumns = new LinkedHashMap<>();
        rag_usage_ledgerColumns.put("id", new ColumnSpec("text", true, "(gen_random_uuid())::text"));
        rag_usage_ledgerColumns.put("created_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        rag_usage_ledgerColumns.put("usage_day", new ColumnSpec("date", true, null));
        rag_usage_ledgerColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        rag_usage_ledgerColumns.put("trace_id", new ColumnSpec("character varying(32)", false, null));
        rag_usage_ledgerColumns.put("model_config_id", new ColumnSpec("character varying(100)", true, null));
        rag_usage_ledgerColumns.put("call_kind", new ColumnSpec("character varying(20)", true, null));
        rag_usage_ledgerColumns.put("entry", new ColumnSpec("character varying(20)", true, null));
        rag_usage_ledgerColumns.put("input_tokens", new ColumnSpec("integer", true, null));
        rag_usage_ledgerColumns.put("output_tokens", new ColumnSpec("integer", true, null));
        rag_usage_ledgerColumns.put("cost", new ColumnSpec("numeric(14,6)", true, null));
        rag_usage_ledgerColumns.put("price_version", new ColumnSpec("character varying(100)", true, null));
        columns.put("rag_usage_ledger", java.util.Collections.unmodifiableMap(rag_usage_ledgerColumns));
        constraints.put("rag_usage_ledger", List.of(
                new ObjectSpec("rag_usage_ledger_amounts_check",
                        "CHECK ((((entry)::text = 'ADJUSTMENT'::text) OR ((input_tokens >= 0) AND (output_tokens >= 0) AND (cost >= (0)::numeric))))"),
                new ObjectSpec("rag_usage_ledger_call_kind_check",
                        "CHECK (((call_kind)::text = ANY ((ARRAY['EMBEDDING'::character varying, 'GENERATION'::character varying])::text[])))"),
                new ObjectSpec("rag_usage_ledger_entry_check",
                        "CHECK (((entry)::text = ANY ((ARRAY['RESERVED'::character varying, 'ADJUSTMENT'::character varying])::text[])))"),
                new ObjectSpec("rag_usage_ledger_pkey",
                        "PRIMARY KEY (id)")));
        constraintIndexes.put("rag_usage_ledger", List.of(
                new ObjectSpec("rag_usage_ledger_pkey",
                        "CREATE UNIQUE INDEX rag_usage_ledger_pkey ON public.rag_usage_ledger USING btree (id)")));
        secondaryIndexes.put("rag_usage_ledger", List.of(
                new ObjectSpec("rag_usage_ledger_day_subject_idx",
                        "CREATE INDEX rag_usage_ledger_day_subject_idx ON public.rag_usage_ledger USING btree (usage_day, subject)")));
        privileges.put("rag_usage_ledger", Map.of(SchemaContract.ROLE_READER, Set.of("INSERT", "SELECT")));

        // knowledge_base
        Map<String, ColumnSpec> knowledge_baseColumns = new LinkedHashMap<>();
        knowledge_baseColumns.put("id", new ColumnSpec("character varying(64)", true, null));
        knowledge_baseColumns.put("name", new ColumnSpec("character varying(200)", true, null));
        knowledge_baseColumns.put("visibility", new ColumnSpec("character varying(12)", true, null));
        knowledge_baseColumns.put("created_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        knowledge_baseColumns.put("created_by", new ColumnSpec("character varying(200)", true, null));
        columns.put("knowledge_base", java.util.Collections.unmodifiableMap(knowledge_baseColumns));
        constraints.put("knowledge_base", List.of(
                new ObjectSpec("knowledge_base_id_check",
                        "CHECK (((id)::text ~ '^kb-[a-z0-9][a-z0-9-]{0,60}$'::text))"),
                new ObjectSpec("knowledge_base_pkey",
                        "PRIMARY KEY (id)"),
                new ObjectSpec("knowledge_base_visibility_check",
                        "CHECK (((visibility)::text = ANY ((ARRAY['OPEN'::character varying, 'RESTRICTED'::character varying])::text[])))")));
        constraintIndexes.put("knowledge_base", List.of(
                new ObjectSpec("knowledge_base_pkey",
                        "CREATE UNIQUE INDEX knowledge_base_pkey ON public.knowledge_base USING btree (id)")));
        secondaryIndexes.put("knowledge_base", List.of());
        privileges.put("knowledge_base", Map.of(SchemaContract.ROLE_INGEST, Set.of("SELECT"), SchemaContract.ROLE_READER, Set.of("SELECT")));

        // kb_grant
        Map<String, ColumnSpec> kb_grantColumns = new LinkedHashMap<>();
        kb_grantColumns.put("kb_id", new ColumnSpec("character varying(64)", true, null));
        kb_grantColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        kb_grantColumns.put("permission", new ColumnSpec("character varying(10)", true, null));
        kb_grantColumns.put("granted_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        kb_grantColumns.put("granted_by", new ColumnSpec("character varying(200)", true, null));
        columns.put("kb_grant", java.util.Collections.unmodifiableMap(kb_grantColumns));
        constraints.put("kb_grant", List.of(
                new ObjectSpec("kb_grant_kb_fkey",
                        "FOREIGN KEY (kb_id) REFERENCES knowledge_base(id) ON DELETE CASCADE"),
                new ObjectSpec("kb_grant_permission_check",
                        "CHECK (((permission)::text = ANY ((ARRAY['READ'::character varying, 'WRITE'::character varying])::text[])))"),
                new ObjectSpec("kb_grant_pkey",
                        "PRIMARY KEY (kb_id, subject, permission)"),
                new ObjectSpec("kb_grant_subject_check",
                        "CHECK (((subject)::text ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous)$'::text))")));
        constraintIndexes.put("kb_grant", List.of(
                new ObjectSpec("kb_grant_pkey",
                        "CREATE UNIQUE INDEX kb_grant_pkey ON public.kb_grant USING btree (kb_id, subject, permission)")));
        secondaryIndexes.put("kb_grant", List.of());
        privileges.put("kb_grant", Map.of(SchemaContract.ROLE_READER, Set.of("DELETE", "INSERT", "SELECT")));

        // document_acl
        Map<String, ColumnSpec> document_aclColumns = new LinkedHashMap<>();
        document_aclColumns.put("document_id", new ColumnSpec("text", true, null));
        document_aclColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        document_aclColumns.put("granted_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        document_aclColumns.put("granted_by", new ColumnSpec("character varying(200)", true, null));
        columns.put("document_acl", java.util.Collections.unmodifiableMap(document_aclColumns));
        constraints.put("document_acl", List.of(
                new ObjectSpec("document_acl_document_fkey",
                        "FOREIGN KEY (document_id) REFERENCES document_master(id) ON DELETE CASCADE"),
                new ObjectSpec("document_acl_pkey",
                        "PRIMARY KEY (document_id, subject)"),
                new ObjectSpec("document_acl_subject_check",
                        "CHECK (((subject)::text ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous|nobody)$'::text))")));
        constraintIndexes.put("document_acl", List.of(
                new ObjectSpec("document_acl_pkey",
                        "CREATE UNIQUE INDEX document_acl_pkey ON public.document_acl USING btree (document_id, subject)")));
        secondaryIndexes.put("document_acl", List.of());
        privileges.put("document_acl", Map.of(SchemaContract.ROLE_READER, Set.of("DELETE", "INSERT", "SELECT")));

        // rag_principal_role
        Map<String, ColumnSpec> rag_principal_roleColumns = new LinkedHashMap<>();
        rag_principal_roleColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        rag_principal_roleColumns.put("role", new ColumnSpec("character varying(20)", true, null));
        rag_principal_roleColumns.put("granted_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        rag_principal_roleColumns.put("granted_by", new ColumnSpec("character varying(200)", true, null));
        columns.put("rag_principal_role", java.util.Collections.unmodifiableMap(rag_principal_roleColumns));
        constraints.put("rag_principal_role", List.of(
                new ObjectSpec("rag_principal_role_pkey",
                        "PRIMARY KEY (subject, role)"),
                new ObjectSpec("rag_principal_role_role_check",
                        "CHECK (((role)::text = ANY ((ARRAY['READER'::character varying, 'KB_EDITOR'::character varying, 'EVALUATOR'::character varying, 'ADMIN'::character varying])::text[])))"),
                new ObjectSpec("rag_principal_role_subject_check",
                        "CHECK (((subject)::text ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous)$'::text))")));
        constraintIndexes.put("rag_principal_role", List.of(
                new ObjectSpec("rag_principal_role_pkey",
                        "CREATE UNIQUE INDEX rag_principal_role_pkey ON public.rag_principal_role USING btree (subject, role)")));
        secondaryIndexes.put("rag_principal_role", List.of());
        privileges.put("rag_principal_role", Map.of(SchemaContract.ROLE_READER, Set.of("DELETE", "INSERT", "SELECT")));

        // audit_event
        Map<String, ColumnSpec> audit_eventColumns = new LinkedHashMap<>();
        audit_eventColumns.put("id", new ColumnSpec("text", true, "(gen_random_uuid())::text"));
        audit_eventColumns.put("occurred_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"));
        audit_eventColumns.put("subject", new ColumnSpec("character varying(200)", true, null));
        audit_eventColumns.put("action", new ColumnSpec("character varying(60)", true, null));
        audit_eventColumns.put("target", new ColumnSpec("character varying(300)", false, null));
        audit_eventColumns.put("outcome", new ColumnSpec("character varying(20)", true, null));
        audit_eventColumns.put("correlation_id", new ColumnSpec("character varying(64)", false, null));
        audit_eventColumns.put("trace_id", new ColumnSpec("character varying(32)", false, null));
        audit_eventColumns.put("details", new ColumnSpec("jsonb", true, "'{}'::jsonb"));
        columns.put("audit_event", java.util.Collections.unmodifiableMap(audit_eventColumns));
        constraints.put("audit_event", List.of(
                new ObjectSpec("audit_event_outcome_check",
                        "CHECK (((outcome)::text = ANY ((ARRAY['SUCCEEDED'::character varying, 'DENIED'::character varying, 'FAILED'::character varying])::text[])))"),
                new ObjectSpec("audit_event_pkey",
                        "PRIMARY KEY (id)")));
        constraintIndexes.put("audit_event", List.of(
                new ObjectSpec("audit_event_pkey",
                        "CREATE UNIQUE INDEX audit_event_pkey ON public.audit_event USING btree (id)")));
        secondaryIndexes.put("audit_event", List.of(
                new ObjectSpec("audit_event_occurred_at_idx",
                        "CREATE INDEX audit_event_occurred_at_idx ON public.audit_event USING btree (occurred_at)")));
        privileges.put("audit_event", Map.of(SchemaContract.ROLE_READER, Set.of("INSERT", "SELECT")));

        COLUMNS = java.util.Collections.unmodifiableMap(columns);
        CONSTRAINTS = java.util.Collections.unmodifiableMap(constraints);
        CONSTRAINT_INDEXES = java.util.Collections.unmodifiableMap(constraintIndexes);
        SECONDARY_INDEXES = java.util.Collections.unmodifiableMap(secondaryIndexes);
        PRIVILEGES = java.util.Collections.unmodifiableMap(privileges);
    }
}
