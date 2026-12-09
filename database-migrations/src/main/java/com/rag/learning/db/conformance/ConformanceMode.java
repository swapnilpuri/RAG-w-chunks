package com.rag.learning.db.conformance;

/** What a conformance check expects of the database. */
public enum ConformanceMode {
    /**
     * Read-only structural pre-check of an existing database without migration history, before anything
     * is changed (before the backup and the bootstrap): server and extension versions, the V1 tables,
     * columns, types, dimensions, nullability, defaults, constraints and indexes, and the absence of a
     * history table. Roles, ownership and privileges are reported as facts only.
     */
    ADOPTION_V1_STRUCTURE,
    /**
     * Final gate before an explicit adoption baseline at V1: everything in
     * {@link #ADOPTION_V1_STRUCTURE}, plus the bootstrap (roles, memberships, ownership, identity marker,
     * PUBLIC privilege removal) must already have been applied.
     */
    ADOPTION_V1,
    /** A fully migrated database at the latest version of this build: everything must match. */
    FULL
}
