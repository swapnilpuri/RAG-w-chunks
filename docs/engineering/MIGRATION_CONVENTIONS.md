# Database migration conventions

Status: M2 deliverable (roadmap M2 "Migration conventions"; AC-M2-02). It codifies the practice established by HD-04, ADR-0001 and ADR-0002.

1. **Owner.** Only `database-migrations` contains migrations: `src/main/resources/db/rag-migrations/V<major>[_<minor>]__<snake_case>.sql`. They are applied only by its command line, as `rag_schema_owner`, after explicit adoption (HD-04). The services verify the schema at startup; they never migrate.
2. **Additive by default.**
   - New tables, nullable columns and constraints added `NOT VALID` then validated.
   - A destructive change (drop, narrowing type change, rewrite of existing data) needs an ADR and, from G3 on, a gate decision.
   - Back-fills that assign existing rows must be **lossless and verified inside the migration**: row counts and content checksums before and after, and `RAISE EXCEPTION` on any difference (V5 does this for the default KB).
3. **Prerequisite block.** Every migration starts with a `DO` block that checks the role and the prerequisites, and fails with an actionable message.
4. **Grants in the same migration.**
   - `REVOKE ALL … FROM PUBLIC`, then the minimum grants per runtime role.
   - Append-only tables get INSERT and SELECT only.
   - Registries (immutable) get INSERT and SELECT only.
5. **Manifest and contract.**
   - Add the version and its Flyway checksum to `rag-migrations-manifest.properties`. `SchemaContractTest` recomputes the checksums.
   - Extend `SchemaContract` and the conformance checker for every object the services rely on.
6. **Rollback.** A manual script in `db/rag-manual/rollback-v<N>.sql` (Flyway Community does not run undo). It is tested in the DB lane: apply, roll back, re-apply.
7. **Tests.**
   - A DB-lane test applies the migration to an empty database and to a database populated at the previous version.
   - It verifies the grants: the runtime roles are refused the operations they must not have.
8. **Protected data.** Migrations are never run against the protected legacy volume or container (AC-M1.1-07 stays OPEN_NOT_AUTHORIZED).
9. **Naming.**
   - Tables: singular `snake_case`, with the `rag_` prefix for platform tables (registries, traces, usage). The content tables keep their historical names.
   - Constraints: `<table>_<column>_<kind>` (`_check`, `_key`, `_fkey`).
