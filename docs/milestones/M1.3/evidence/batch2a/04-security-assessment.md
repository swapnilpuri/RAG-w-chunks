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
| GHSA-xxph-c9ww-hj94 (CVE-2026-102554) | `com.google.guava:guava` | 33.4.0-android | 33.7.2-android | HIGH | demorag → `spring-ai-starter-model-google-genai(-embedding)` 2.0.3 → `google-genai` 1.65.0 → `google-auth-library-oauth2-http` 1.33.0 → guava | Needs Java deserialization (`ObjectInputStream`) of attacker-supplied `CompactHashMap` / `CompactHashSet` / `MapMakerInternalMap`. demorag never deserializes Java objects from untrusted input (HTTP payloads are JSON via Jackson). **Not reachable.** | Not applicable to this deployment. Overriding a provider SDK's transitive Guava is general dependency remediation, not a framework-compatibility change. Allocated to **SEC-004b (M1.4)**; flagged for the owner. Residual risk: low (unreachable). |
| GHSA-xxph-c9ww-hj94 | `com.google.guava:guava` | 32.1.3-jre | 33.7.2 (jre line) | HIGH | ingestion → `google-cloud-aiplatform` 3.34.0 (root pin) → guava | No ingestion class imports `com.google.cloud` or uses the AI Platform client: the dependency is declared but unused. **Not reachable.** | SEC-004b (M1.4): remove or upgrade the unused dependency. Residual risk: low. |
| GHSA-4265-ccf5-phj5 (CVE-2024-26308) | `org.apache.commons:commons-compress` | 1.24.0 (root pin) | 1.26.0 | MODERATE | ingestion (direct pin; used by POI) | Pack200 unpacking. POI reads OOXML through ZIP only and never uses Pack200. **Not reachable.** | ARCH-002 / SEC-004b (M1.4); the pin is tied to the recorded POI writer incompatibility. |
| GHSA-4g9r-vxhx-9pgx (CVE-2024-25710) | `org.apache.commons:commons-compress` | 1.24.0 (root pin) | 1.26.0 | MODERATE | as above | DUMP archive format; not used. **Not reachable.** | ARCH-002 / SEC-004b (M1.4) |
| GHSA-gmg8-593g-7mv3 (CVE-2025-31672) | `org.apache.poi:poi-ooxml` | 5.2.5 (root pin) | 5.4.0 | MODERATE | ingestion (direct pin) | Improper input validation when parsing OOXML (duplicate ZIP entry names). The ingestion service parses DOCX / XLSX files from its local input folder. **Reachable for files an operator places there.** | Existing finding scope: ARCH-002 / SEC-004b (M1.4). Not High or Critical; unchanged by this batch. |

No applicable High or Critical advisory remains open, so nothing triggers escalation (package §16, item 12). The reachable POI advisory (MODERATE) and both unreachable Guava advisories (HIGH) remain recorded for the owner's review and for SEC-004b. **Residual risk is not accepted by this batch.** Acceptance is the owner's decision.

## 3. Scope boundary

- SEC-004a (this batch): framework-generation upgrade and the advisories it resolves.
- SEC-004b (M1.4, unchanged allocation): PDFBox, POI, POI OOXML schemas, XMLBeans, Commons Compress, Commons Collections, OkHttp, Google Cloud AI Platform, Guava, Angular and npm advisories, plus CI scanning (OSV-Scanner, npm audit).
- Unrelated existing security findings remain recorded in [SECURITY_ASSESSMENT.md](../../../../assessment/SECURITY_ASSESSMENT.md) and the findings register.

## 4. Other security-relevant observations

- No enterprise or commercial dependency, and no non-public repository: the build resolves from Maven Central only.
- spring-dotenv's Boot 4 integration applies relaxed binding to `.env` keys. The real environment still takes precedence, and values are not exported to system properties (both asserted by the positive control). `.env` remains a developer convenience and is never loaded in tests.
- Workflow permissions, secrets references and pinned action SHAs are unchanged.
