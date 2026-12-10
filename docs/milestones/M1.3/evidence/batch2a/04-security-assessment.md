# CP-2A-04: dependency vulnerability assessment (SEC-004a)

Method: the resolved dependency graph of every module, from `mvn dependency:tree` in all scopes, was matched against the OSV.dev database (`/v1/querybatch`, ecosystem Maven; OSV aggregates GitHub Security Advisories and NVD) on 2026-12-10. Advisory details come from `/v1/vulns/<id>`. Only public coordinates were sent. This is a point-in-time check of known advisories. It does not prove the graph free of vulnerabilities, and upstream release notes were not treated as such proof.

## 1. Result

| Graph | Distinct artifacts (group:artifact:version) | Artifacts with advisories | Advisories |
|---|---:|---:|---:|
| Baseline `e7a1e08` | 298 | 27 | 87 |
| Batch 2A | 316 | **4** | **5** |

The upgrade resolves 82 of the baseline's 87 advisories, all through framework-managed versions (no non-framework pin was changed): Tomcat 10.1.46 (20), Spring MVC 6.2.11 (13), Jackson databind / core 2.19.2 (16), Spring Data Commons 3.5.4 (4), Logback 1.5.18 (4), Spring Expression / Web / Core 6.2.11 (6), Spring AI 1.1.0-M3 (5, including GHSA-q62f-h9x2-gcqc), Spring Boot 3.5.6 / autoconfigure / devtools (3), Camel support 4.2.0 (2), PostgreSQL JDBC 42.7.7 (2), Micrometer 1.15.4 (2), protobuf 3.25.1, grpc-netty-shaded 1.60.0, log4j-api 2.24.3, spring-retry 2.0.12 and assertj 3.27.4 (test). The exact framework targets themselves have no OSV advisory: Boot 4.1.3, Framework 7.0.11, Spring AI 2.0.3, Camel 4.22.3 and Tomcat 11.0.27 (see [01](01-dependency-compatibility-baseline.md) §6).

## 2. Remaining advisories and disposition

All four were already present in the baseline graph at the same versions. The upgrade did not introduce them.

| Advisory | Dependency | Resolved | Fixed in | Severity | Path | Applicability / reachability | Disposition |
|---|---|---|---|---|---|---|---|
| GHSA-xxph-c9ww-hj94 (CVE-2026-102554) | `com.google.guava:guava` | 33.4.0-android | 33.7.2-android | HIGH | demorag → `spring-ai-starter-model-google-genai(-embedding)` 2.0.3 → `google-genai` 1.65.0 → `google-auth-library-oauth2-http` 1.33.0 → guava | Needs native Java deserialization (`ObjectInputStream`) of attacker-supplied data that contains `CompactHashMap` / `CompactHashSet` / `MapMakerInternalMap`. The Guava classes are deserialization *targets*, so **any** deserialization source in the process matters, and the absence of Guava imports proves nothing. Focused static analysis ([§2a](#2a-native-java-deserialization-reachability-rev-b2a-05)): no application-owned deserialization. Each of the 18 library deserialization sources on the demorag runtime classpath is behind a feature that is not configured, or reads only in-process or local, trusted data. HTTP payloads are JSON (Jackson 3, no polymorphic typing). **No reachable path identified in the current configuration** (confidence in §2a). | Not escalated: no materially applicable path was established. Overriding a provider SDK's transitive Guava is general dependency remediation, not a framework-compatibility change. Allocated to **SEC-004b (M1.4)**; flagged for the owner, with the precautions in §2b. Residual risk is low in the current configuration. **It is not accepted.** |
| GHSA-xxph-c9ww-hj94 | `com.google.guava:guava` | 32.1.3-jre | 33.7.2 (jre line) | HIGH | ingestion → `google-cloud-aiplatform` 3.34.0 (root pin) → guava | The AI Platform client is declared but unused: no ingestion source or compiled class references `com.google.cloud` or `com.google.common`. It is still packaged in the boot jar (`BOOT-INF/lib/guava-32.1.3-jre.jar`), so it counts as on the classpath. Static analysis (§2a): no application-owned deserialization, and none of the 35 library deserialization sources on the ingestion runtime classpath is fed by the Camel file route or by any configured component. **No reachable path identified in the current configuration.** | SEC-004b (M1.4): remove or upgrade the unused dependency. Residual risk is low in the current configuration. **It is not accepted.** |
| GHSA-4265-ccf5-phj5 (CVE-2024-26308) | `org.apache.commons:commons-compress` | 1.24.0 (root pin) | 1.26.0 | MODERATE | ingestion (direct pin; used by POI) | Pack200 unpacking. POI reads OOXML through ZIP only and never uses Pack200. **Not reachable.** | ARCH-002 / SEC-004b (M1.4); the pin is tied to the recorded POI writer incompatibility. |
| GHSA-4g9r-vxhx-9pgx (CVE-2024-25710) | `org.apache.commons:commons-compress` | 1.24.0 (root pin) | 1.26.0 | MODERATE | as above | DUMP archive format; not used. **Not reachable.** | ARCH-002 / SEC-004b (M1.4) |
| GHSA-gmg8-593g-7mv3 (CVE-2025-31672) | `org.apache.poi:poi-ooxml` | 5.2.5 (root pin) | 5.4.0 | MODERATE | ingestion (direct pin) | Improper input validation when parsing OOXML (duplicate ZIP entry names). **Reachable through the existing DOCX / XLSX ingestion:** the Camel file route accepts `docx` / `xlsx` from `document.input.path`, and `StreamingDocumentProcessor` / `DocumentProcessor` open them with `XWPFDocument` / `XWPFWordExtractor` and `XSSFWorkbook` (POI 5.2.5). Anyone who can write to the input folder controls the input. | Existing finding scope: ARCH-002 / SEC-004b (M1.4). Not High or Critical; unchanged by this batch. Precautions until remediation: §2b. |

No materially applicable High or Critical advisory has been established, so nothing triggers escalation (package §16, item 12; corrective package REV-B2A-05). The reachable POI advisory (MODERATE) and both unreachable Guava advisories (HIGH) remain recorded for the owner's review and for SEC-004b. **Residual risk is not accepted by this batch.** Acceptance is the owner's decision.

## 2a. Native Java deserialization reachability (REV-B2A-05)

The independent review (REV-B2A-05) noted that the absence of direct Guava imports does not show that the Guava advisory is unreachable. This section replaces that argument with focused static analysis of exact head `e3ca304` (no production code has changed since). No deserialization payload was built or sent, and no service was started for this analysis.

**Method.**
1. **Application code:** all 113 Java source files (main and test) were searched for `ObjectInputStream`, `readObject`, `readResolve`, `readExternal`, `XMLDecoder`, `SerializationUtils`, `Serializable`, XStream, Jackson default typing and `@JsonTypeInfo`. The 80 compiled main classes were scanned for references to `java/io/ObjectInputStream`, `com/google/common` and `com/google/cloud`.
2. **Transitive libraries:** the runtime-scope classpath of each module (compile + runtime, test excluded) came from `dependency:build-classpath -DincludeScope=runtime`: demorag 136 jars, ingestion 230, database-migrations 9. Each class file's constant pool was parsed (nothing was loaded or executed) to find **deserialization sources**, meaning classes that call the constructor of `ObjectInputStream` or a subclass of it. Two further hops found the callers of those helpers. Classes that only implement `readObject` are deserialization *targets* (Guava's own vulnerable classes are among them). They matter only when a source exists.
3. **Configuration and entry points:** the sources were triaged against the application properties, the absence of logback / log4j configuration files, Dockerfiles or start scripts, the Camel route, the JPA entity field types, the HTTP controllers and the packaged boot jars.

**Results.**

| Item | demorag | ingestion | database-migrations |
|---|---|---|---|
| Guava on the runtime classpath | 33.4.0-android (via `google-genai` → `google-auth-library-oauth2-http`) | 32.1.3-jre (via unused `google-cloud-aiplatform`) | none |
| Application-owned native deserialization | **none** (0 of 25 classes) | **none** (0 of 24). `PGVectorType.disassemble/assemble` uses `Serializable` only as Hibernate's cache-disassembly type and returns a `String` | **none** (0 of 31) |
| Library deserialization sources (sites / jars) | 18 / 10 | 35 / 18 | 2 / 2 (no Guava) |

| Library deserialization source | Module | Gate in this repository | Status |
|---|---|---|---|
| Tomcat `StandardManager` / `StoreBase` (session persistence and stores) | both | Spring Boot persists sessions only with `server.servlet.session.persistent=true`, which is not set. No session store is configured, and the data would be a local file the server wrote itself. | not active |
| logback `SocketNode` / `HardenedLoggingEventInputStream`, `SerializedModelConfigurator`; Boot `SpringBootJoranConfigurator$ModelReader` | both | They need socket receivers or serialized models in a logback configuration, or AOT-generated classpath resources. The repository has no logback XML and no AOT processing. The receivers use an allow-list. | not active |
| spring-boot-devtools `HttpRestartServer` (remote restart) | demorag | `RemoteDevToolsAutoConfiguration` needs `spring.devtools.remote.secret` (not set). Devtools is `runtime` + `optional` and is absent from the repackaged `demorag-0.0.1-SNAPSHOT.jar`. | not active; absent from the deployable jar |
| Spring `DefaultDeserializer` / `SerializationDelegate` / `DeserializingConverter`; `ConcurrentMapCache` store-by-value; JCache `CacheResultInterceptor` | both | They need Spring caching with store-by-value or JCache annotations (no `@EnableCaching` or `@Cacheable` anywhere). Spring Session, Redis, JMS, AMQP, Kafka, Spring Integration, Hazelcast and Actuator are not on either classpath. | not active |
| Hibernate `SerializationHelper` (via `SerializableJavaType`, primitive-array and collection-as-binary Java types, `CacheableFileXmlSource`) | ingestion | Entity fields are `String`, `Integer`, `LocalDateTime`, JSON-as-String, a `@OneToMany` / `@ManyToOne` association and `PGvector` through a string-based custom `UserType`. There are no `Serializable`, array-as-binary or `hbm.xml` mappings. | not active |
| Camel `CamelObjectInputStream`, `ClassLoadingAwareObjectInputStream` | ingestion | Nothing on the classpath calls them (second-hop scan). The components that would (HTTP with `allowJavaSerializedObject`, JMS object messages, Netty / Mina object codecs, JDBC or LevelDB aggregation repositories) are absent. The file route only converts the body to `java.io.File`. | not active |
| grpc-netty-shaded `ObjectDecoder` | ingestion | It is installed only by an explicit Netty pipeline. gRPC does not use it, and the AI Platform client is unused. | not active |
| google-http-client `IOUtils.deserialize` (`FileDataStoreFactory`, memory data store) | both | Used for OAuth credential stores in installed-app flows. Provider access is API-key mode, and no data store factory is configured. | not active |
| aspectjweaver caches and `AsmManager`; spring-data-jpa `JSqlParserQueryEnhancer` | ingestion | They need load-time weaving (not configured) or JSqlParser (not on the classpath). | not active |
| commons-io `ValidatingObjectInputStream` / `ClassLoaderObjectInputStream`; commons-collections4 `PrototypeFactory`; HttpClient 4 `BasicAuthCache`; log4j-api `SerializationUtil`; jakarta.activation `CommandInfo`; pgjdbc `BaseDataSource` | both | No caller feeds them external data. They are utility classes without a caller, in-process clones of their own objects, `readObject` of their own fields (targets), or classpath `.ser` resources. | not an entry point |
| Flyway `EncryptionUtils` (licence key) | migrations CLI | Needs a Flyway Teams licence key (not configured). This classpath has no Guava. | not relevant |

**Entry points.**
- demorag: HTTP `GET/POST /api/rag/v1/ask`, `GET /api/rag/v1/ask-enhanced` and `/health`. The POST body is a JSON `Map<String, String>` read by Jackson 3 without polymorphic typing. `/api/debug/**` exists only in the loopback-bound dev profile. Spring MVC 7 registers no Java-serialization message converter.
- ingestion: the Camel file consumer on the local input folder, and an embedded Tomcat with no controllers.
- Provider responses: JSON through Jackson, Gson and OkHttp.
- migrations CLI: arguments, SQL and `pg_dump` archives.

None of these reaches a native deserialization source.

**Confidence and limitations.**
- **Demonstrated (high confidence):** application-owned code contains no native Java deserialization. Source and compiled classes agree.
- **Assessed (medium-high confidence):** no transitive path is reachable in the current configuration. The analysis is static and reads constant pools. It does not see reflective or `MethodHandle` invocation, runtime-generated classes, or jars added at deployment. Which auto-configurations are active was inferred from the classpath, the properties and the documented conditions, not from a condition-evaluation report of a production start (that needs a real database and provider configuration).
- **Not covered:** deployment-level JVM settings such as remote JMX/RMI, agents or extra classpath entries. The repository ships no Dockerfile or start script. Operator configuration changes that enable any gate in the table above are also not covered.
- Whether a Guava gadget chain actually works was not assessed, because no deserialization source was found. No exploit or payload was executed.

## 2b. Operational precautions pending SEC-004b / ARCH-002 (recommendations; not risk acceptance)

**Guava (GHSA-xxph-c9ww-hj94):**
1. Do not enable any gate in §2a without repeating this analysis. That covers persistent servlet sessions, Spring Session, store-by-value or JCache caching, devtools remote restart (`spring.devtools.remote.secret`), logback socket receivers, remote JMX/RMI, and Camel components or data formats that carry Java-serialized objects.
2. Do not deploy devtools. The repackaged jar already excludes it.
3. SEC-004b should remove the unused `google-cloud-aiplatform` dependency from ingestion. That removes Guava 32.1.3-jre and grpc-netty-shaded from that service. It should also evaluate a process-wide `jdk.serialFilter` as defence in depth.

**POI OOXML (CVE-2025-31672, reachable):**
1. Ingest DOCX / XLSX only from trusted sources. Restrict write access to `document.input.path` to the operator account, and do not expose it through network shares, synchronised folders or upload endpoints.
2. Treat third-party Office files as untrusted. Process them in a separate, disposable environment before placing them in the input folder.
3. Keep POI's `ZipSecureFile` limits at their defaults; the repository does not override them. Review the failure folder and the ingestion logs for rejected or partially parsed documents.

**Commons Compress (CVE-2024-26308, CVE-2024-25710; not reachable):** do not add Pack200 or DUMP archive handling before the ARCH-002 / SEC-004b upgrade.

These precautions are recommendations for the owner, who decides on any residual risk. Guava, POI, Commons Compress and other pinned dependencies are not changed in Batch 2A.

## 3. Scope boundary

- SEC-004a (this batch): framework-generation upgrade and the advisories it resolves.
- SEC-004b (M1.4, unchanged allocation): PDFBox, POI, POI OOXML schemas, XMLBeans, Commons Compress, Commons Collections, OkHttp, Google Cloud AI Platform, Guava, Angular and npm advisories, plus CI scanning (OSV-Scanner, npm audit).
- Unrelated existing security findings remain recorded in [SECURITY_ASSESSMENT.md](../../../../assessment/SECURITY_ASSESSMENT.md) and the findings register.

## 4. Other security-relevant observations

- No enterprise or commercial dependency, and no non-public repository: the build resolves from Maven Central only.
- spring-dotenv's Boot 4 integration applies relaxed binding to `.env` keys. The real environment still takes precedence, and values are not exported to system properties (both asserted by the positive control). `.env` remains a developer convenience and is never loaded in tests.
- Workflow permissions, secrets references and pinned action SHAs are unchanged.
