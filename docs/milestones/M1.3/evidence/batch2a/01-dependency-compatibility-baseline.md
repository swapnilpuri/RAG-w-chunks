# CP-2A-01: dependency compatibility and security baseline (SEC-004a)

Recorded 2026-12-10, before any source change. Baseline: `main` @ `e7a1e086f5fbddacde60468ca743dee62499618a` (tree `4bdfdb97a89f9b6a7fe7290f8a4c8dce869f2271`, parents `394e8cf` and `16cbc8a`, signed merge of PR #13). Approved targets: EXC-SEC-004a-01 / HD-08a (revised).

## 1. Public availability of the exact approved targets (Maven Central, HTTP 200)

| Artifact | Version | Result |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-parent` | 4.1.3 | available |
| `org.springframework.ai:spring-ai-bom` | 2.0.3 | available |
| `org.apache.camel.springboot:camel-spring-boot-bom` | 4.22.3 | available |
| `org.apache.camel:camel-bom` | 4.22.3 | available |

No enterprise repository, credential or commercial artifact is needed. Newer releases exist (Camel 4.23.0 and 4.24.0, Spring AI 2.1.0). They are **not** used, as the exception requires.

## 2. Mutual compatibility (from the published POMs, not assumed)

| Framework | Built against | Source |
|---|---|---|
| Camel Spring Boot 4.22.3 | Spring Boot **4.1.3**, Spring Framework 7.0.11, Jackson 3.2.4 / Jackson 2 2.22.4 | `camel-spring-boot-parent-4.22.3.pom` |
| Spring AI 2.0.3 | Spring Boot **4.1.3** (`spring-boot-autoconfigure:4.1.3` in `spring-ai-autoconfigure-model-google-genai`), Spring Framework 7.0.11, Jackson 3.1.8 | module POMs |
| Spring Boot 4.1.3 | Spring Framework 7.0.11, Jackson 3.1.8 plus `jackson-2-bom` 2.21.8, Hibernate 7.4.15, Flyway 12.4.0 (managed), PostgreSQL JDBC 42.7.14, Tomcat 11.0.27, JUnit Jupiter 6.0.3 | `spring-boot-dependencies-4.1.3.pom` |

All three targets were released against the same Boot and Framework line, so no generation is mixed.

## 3. Provider adapters in Spring AI 2.0.3

- Used today: `spring-ai-starter-model-google-genai` (chat, `gemini-2.5-flash`) and `spring-ai-starter-model-google-genai-embedding`, plus `spring-ai-client-chat`, `spring-ai-vector-store` and `spring-ai-starter-vector-store-pgvector` (dev-only diagnostics, CF-B1-07). All exist in the 2.0.3 BOM.
- **Vertex AI Gemini chat** (`spring-ai-starter-model-vertex-ai-gemini`) is **not** in the 2.0.3 BOM; only `spring-ai-vertex-ai-embedding` remains. The repository declares it only in a commented-out block, so no migration of an active integration is needed. The supported route remains Google GenAI (`google-genai` SDK 1.65.0).
- **OpenAI**: `spring-ai-openai` 2.0.3 is built on `com.openai:openai-java-core` 4.101.0 (no longer Spring's own REST client). The repository declares it only in a commented-out block, so it is not active and nothing changes.
- The commented `spring-ai-google-genai` `1.1.0-M3` override is the only explicit milestone pin besides the `spring-ai.version` property (both removed).

## 4. Required compatibility changes identified

| Area | Finding | Planned change |
|---|---|---|
| spring-dotenv 4.0.0 | Its only hook, `DotenvApplicationRunListener`, overrides `environmentPrepared(org.springframework.boot.ConfigurableBootstrapContext, …)`. Boot 4 moved that type to `org.springframework.boot.bootstrap`, so the override no longer matches and `.env` loading would silently stop (a behaviour regression). | Replace with the same library's Boot 4 integration, `me.paulschwarz:springboot4-dotenv:5.1.0` (public, Apache-2.0). It registers an `org.springframework.boot.EnvironmentPostProcessor`, reads configuration from `springdotenv.*` (not the classpath `.env.properties`) and names its property source `dotenvPropertySource`. The test isolation must move to an equivalent test-classpath file. |
| Jackson | Boot 4 auto-configures Jackson 3 (`tools.jackson`) only. `IngestionService` and `StreamingIngestionService` inject a Jackson 2 `ObjectMapper`, which is no longer a bean. | Jackson 3-first: inject the auto-configured Jackson 3 `JsonMapper`. Both `EmbeddingService` classes create a private Jackson 2 mapper for the Gemini REST payloads; they are framework-independent and Jackson 2 stays on the classpath through `google-genai`, so the decision is recorded in CP-2A-02. |
| Boot 4 modularisation | `@AutoConfigureMockMvc` moved (`spring-boot-webmvc-test`); `HibernatePropertiesCustomizer` moved to `spring-boot-hibernate`; Data JPA and Flyway are separate modules. | Update imports and starters only where compilation proves it necessary. |
| Hibernate 7 | `PGVectorType` implements `UserType`; signatures may have changed. | Fix only if compilation requires it. |
| Camel 4.2 to 4.22 | `camel-spring-boot-starter` and `camel-file` versions are set per dependency. | Import `camel-spring-boot-bom` 4.22.3 once; verify the route with the existing route tests. |

## 5. Libraries to review (baseline resolved versions; no change unless necessary)

PDFBox 3.0.0, POI / POI OOXML 5.2.5, `poi-ooxml-schemas` 4.1.2, XMLBeans 5.1.1, Commons Compress 1.24.0, Commons Collections4 4.4, OkHttp 4.12.0, Google Cloud AI Platform 3.34.0, spring-dotenv 4.0.0, Flyway 11.7.2, PostgreSQL JDBC 42.7.7 (managed by Boot), pgvector Java 0.1.4. Root pins override Boot's management for the pinned ones. The general remediation of these (SEC-004b, ARCH-002) remains in M1.4.

Flyway: Boot 4.1.3 manages 12.4.0, but the root POM pins `flyway.version` 11.7.2 explicitly, and only `database-migrations` (CLI) and test scope use it. Retain 11.7.2 (HD-04 checksums and the verified PostgreSQL 17 / pgvector behaviour stay unchanged).

## 6. Advisory check of the exact framework targets (OSV.dev batch API, 2026-12-10)

| Coordinates | Advisories |
|---|---|
| spring-boot / -autoconfigure 4.1.3, spring-core / web / webmvc / context / beans 7.0.11 | 0 |
| spring-ai-model / -google-genai / -pgvector-store / -client-chat / -commons 2.0.3 | 0 |
| camel-core / -core-engine / -file / -support 4.22.3, camel-spring-boot 4.22.3 | 0 |
| tomcat-embed-core 11.0.27 | 0 |
| Baseline for comparison: tomcat-embed-core 10.1.46 | 20 |
| Baseline: spring-webmvc 6.2.11 | 13 |
| Baseline: spring-boot 3.5.6 | 1 (GHSA-wwpq-f5c3-7hvx) |
| Baseline: spring-ai-model 1.1.0-M3 | 1 (GHSA-q62f-h9x2-gcqc) |

This covers the framework coordinates only. The whole resolved graph is assessed in CP-2A-04 (`04-security-assessment.md`).

## 7. Before/after dependency analysis strategy

`dependency:tree` for every module, baseline (`e7a1e08`) and final head, compared by `groupId:artifactId` with the resolved version. Baseline trees were produced in `maven:3.9.12-eclipse-temurin-21` with a scratch local repository (no host credentials).

## 8. Optional dependency-graph submission failure (diagnosed)

- Job `Dependency graph submission (main only, optional)` failed in post-merge run 48479644539 (and earlier in 48413140941). The mandatory jobs passed.
- Maven (`depgraph-maven-plugin` 4.0.1) succeeded. The action itself then failed: `TypeError: Cannot read properties of undefined (reading 'forEach')`.
- Reproduced locally: the reactor aggregator `rag-parent` (packaging `pom`, no dependencies) produces `dependency-graph.json` with `artifacts` but **no `dependencies` key**. The pinned action (`571e99aab…`) iterates over that missing key. The three real modules produce complete graphs.
- This is independent of the framework upgrade, because the aggregator has no dependencies before or after.
- Correction options: a newer release of the action (v6.0.1, `a64327a…`), or submitting per module. Both change a third-party, write-scoped workflow step, so they are proposed for owner decision rather than applied in this batch. The job stays optional and isolated (`continue-on-error`, main-only, after the build). No permission was changed.

## 9. Escalation check

No escalation trigger: the exact targets are public and mutually compatible, need no enterprise entitlement, and require no change to the provider, model, authentication, schema or migration SQL.
