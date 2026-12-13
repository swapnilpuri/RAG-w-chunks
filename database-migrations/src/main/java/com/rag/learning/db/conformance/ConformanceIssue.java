package com.rag.learning.db.conformance;

/**
 * One difference between the database catalog and the schema contract.
 *
 * @param code     stable classification code
 * @param object   the catalog object concerned
 * @param expected what the contract requires
 * @param actual   what the catalog shows
 */
public record ConformanceIssue(Code code, String object, String expected, String actual) {

    /** Classification codes. */
    public enum Code {
        SERVER_VERSION_UNSUPPORTED,
        EXTENSION_MISSING,
        EXTENSION_VERSION_UNSUPPORTED,
        TABLE_MISSING,
        UNEXPECTED_RELATION,
        COLUMN_MISSING,
        UNEXPECTED_COLUMN,
        COLUMN_TYPE_MISMATCH,
        EMBEDDING_DIMENSION_INCOMPATIBLE,
        COLUMN_NULLABILITY_MISMATCH,
        COLUMN_DEFAULT_MISMATCH,
        CONSTRAINT_MISSING,
        CONSTRAINT_MISMATCH,
        UNEXPECTED_CONSTRAINT,
        INDEX_MISSING,
        INDEX_MISMATCH,
        INDEX_INVALID,
        UNEXPECTED_INDEX,
        ANN_INDEX_PRESENT_WITHOUT_HISTORY,
        OWNERSHIP_MISMATCH,
        ROLE_MISSING,
        ROLE_ATTRIBUTE_MISMATCH,
        ROLE_MEMBERSHIP_MISMATCH,
        DATABASE_MARKER_MISSING,
        PUBLIC_PRIVILEGE_PRESENT,
        PRIVILEGE_MISSING,
        EXCESS_PRIVILEGE,
        HISTORY_PRESENT,
        HISTORY_MISSING,
        HISTORY_FAILED_MIGRATION,
        HISTORY_VERSION_MISSING,
        HISTORY_UNEXPECTED_VERSION,
        HISTORY_CHECKSUM_MISMATCH,
        FUNCTION_MISSING,
        FUNCTION_MISMATCH,
        RUNTIME_ROLE_NOT_LEAST_PRIVILEGE
    }

    @Override
    public String toString() {
        return code + " " + object + ": expected " + expected + ", found " + actual;
    }
}
