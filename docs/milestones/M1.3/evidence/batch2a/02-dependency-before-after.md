# CP-2A-02: before-and-after dependency matrix (SEC-004a)

Baseline `e7a1e08` against Batch 2A. Sources: `mvn dependency:tree` for every module, in `maven:3.9.12-eclipse-temurin-21` with a scratch local repository. The full per-artifact diff (248 rows: 202 changed, 33 added, 13 removed) is in [02b-resolved-version-diff.tsv](02b-resolved-version-diff.tsv).

## 1. Approved framework targets

| Component | Baseline | Batch 2A | How |
|---|---|---|---|
| Spring Boot | 3.5.6 | **4.1.3** | root parent |
| Spring Framework (managed) | 6.2.11 | 7.0.11 | Boot BOM |
| Spring AI | 1.1.0-M3 | **2.0.3** | `spring-ai-bom` |
| Apache Camel | 4.2.0 | **4.22.3** (LTS) | `camel-spring-boot-bom` and `camel-bom` imports (per-dependency versions removed) |
| Java | 21 | 21 | unchanged (`[21,22)`) |
| Maven wrapper | 3.9.12 | 3.9.12 | unchanged |
| Flyway | 11.7.2 | 11.7.2 | unchanged (explicit pin; Boot 4.1.3 would manage 12.4.0) |
| PostgreSQL / pgvector images | 17.12 / 1.0.0 (pinned digests) | unchanged | |
| Angular | unchanged | unchanged | |

Single generation check on the final graph: every `org.springframework` artifact is 7.0.11, every Boot artifact 4.1.3, every Spring AI artifact 2.0.3, every Camel artifact 4.22.3, Hibernate 7.4.15.Final, Tomcat 11.0.27, Jackson 3 at 3.1.8 and Jackson 2 at 2.21.8. No milestone, RC or snapshot artifact remains.

## 2. Direct dependency changes and their justification

| Change | Module | Justification (EXC-SEC-004a-01) |
|---|---|---|
| `me.paulschwarz:spring-dotenv:4.0.0` → `me.paulschwarz:springboot4-dotenv:5.1.0` | demorag, ingestion | 4.0.0 hooks Boot 3's `SpringApplicationRunListener.environmentPrepared(org.springframework.boot.ConfigurableBootstrapContext, …)`. That type moved in Boot 4, so `.env` loading would silently stop (bytecode check in [01](01-dependency-compatibility-baseline.md) §4). 5.1.0 is the same library's Boot 4 integration (public, Apache-2.0, `dotenv-java` 3.0.0 → 3.2.0). |
| `spring-boot-starter-webmvc-test` (test scope) added | demorag | Boot 4 moved `@AutoConfigureMockMvc` into its own module. Test scope only. |
| `camel-spring-boot-starter`, `camel-file`: version from the imported Camel BOMs | ingestion | One Camel line for all Camel artifacts. |
| commented `spring-ai-google-genai` `1.1.0-M3` override removed | demorag | Milestone pin, required by the package. It was inactive. |

No other direct dependency changed. The root pins that are not framework-managed keep their versions: PDFBox 3.0.0, POI / POI OOXML 5.2.5, `poi-ooxml-schemas` 4.1.2, XMLBeans 5.1.1, Commons Compress 1.24.0, Commons Collections4 4.4, OkHttp 4.12.0, Google Cloud AI Platform 3.34.0, pgvector Java 0.1.4 and Flyway 11.7.2. Their remediation stays in SEC-004b / ARCH-002 (M1.4).

## 3. Notable framework-managed transitive changes

| Artifact | Baseline | Batch 2A | Note |
|---|---|---|---|
| `com.google.genai:google-genai` | 1.17.0 | 1.65.0 | Spring AI 2.0.3's Google GenAI SDK |
| `org.postgresql:postgresql` | 42.7.7 | 42.7.14 | Boot-managed (also bundled in the migrations CLI) |
| `com.zaxxer:HikariCP` | 6.3.3 | 7.0.2 | Boot-managed |
| `org.hibernate.orm:hibernate-core` | 6.6.29.Final | 7.4.15.Final | Boot-managed; `PGVectorType` compiles (deprecation warnings only) |
| `org.apache.tomcat.embed:tomcat-embed-core` | 10.1.46 | 11.0.27 | Boot-managed |
| `com.fasterxml.jackson.core:jackson-databind` | 2.19.2 | 2.21.8 | Jackson 2 bridge (Boot `jackson-2-bom`) |
| `tools.jackson.core:jackson-databind` | absent | 3.1.8 | Boot 4 HTTP and application mapper |
| `com.google.protobuf:protobuf-java` | 3.25.1 | 4.36.2 | via google-genai |
| `io.grpc:grpc-core` | 1.60.0 | 1.84.1 | via google-genai |
| `org.springframework.retry:spring-retry` | 2.0.12 | removed | Spring AI 2 uses `org.springframework.core.retry` (Framework 7) |

## 4. Packaging

- The migrations CLI (`database-migrations-*-cli.jar`) bundles the same artifacts as at the baseline (only Boot-managed versions differ): Flyway core and PostgreSQL support 11.7.2, PostgreSQL JDBC, Flyway's own Jackson 2 and TOML modules, checker-qual and jar-mode tools. Boot 4's `repackage` no longer packages optional dependencies by default, so `<includeOptional>true</includeOptional>` restores this (CI run 48487977516 failed the compose smoke test without it).
- Neither service JAR contains Flyway (checked by listing both JARs), and the Maven Enforcer `ban-flyway-in-services` rule still passes in validate.
