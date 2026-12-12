# Superseded test assertions and test-setup changes (M1.4)

M1.4 changes approved behaviour:
- HD-11a adds API keys, rate limits and budgets.
- FR-MDL-013 disables cloud calls by default.
- SEC-001 and SEC-010 add new configuration namespaces.
- HD-06 adds new error codes.

A few existing assertions therefore had to change. Each change below is **a replacement or an extension, not a removal**:
- No test method was deleted, skipped, disabled or weakened.
- The accepted assertions are kept in full, and each change adds to them.
- The two Angular tests that failed at the baseline were **repaired**. They were neither deleted nor skipped.

Method-level comparison against `8ddadb7`:
- 0 test classes and 0 test methods were removed.
- Unit tests grew from 26 / 136 / 117 (279) to 26 / 161 / 138 (325).
- Angular tests grew from 2 (both failing) to 7 (all passing).
- The DB lane is unchanged at 43 / 22 / 28 (93).

| ID | Test | Baseline assertion | Now | Authority |
|---|---|---|---|---|
| SA-M1.4-01 | `demorag ConfigurationKeyGuardTest.theOwnedEnvironmentNamespacesAreThoseOfTheKnownKeys` | The owned environment prefixes are exactly `RAG_DATABASE_`, `RAG_RETRIEVAL_`, `RAG_PROMPT_` and `RAG_PROVIDER_`. | The same four, plus `RAG_SECURITY_` and `RAG_CORS_`. Unknown keys in these namespaces now also fail startup. | SEC-001, SEC-010 (HD-11a) |
| SA-M1.4-02 | `RagApiContractTest.everyErrorCodeMapsToItsDocumentedStatusAsAProblemDetail` | 8 codes map to their documented statuses. | The 8 accepted mappings are unchanged. `UNAUTHORIZED` 401, `RATE_LIMITED` 429, `CALL_BUDGET_EXHAUSTED` 429, `PROVIDER_DISABLED` 503 and `PROVIDER_BUDGET_EXHAUSTED` 503 are added. The existing size check still forces every future code to be listed. | HD-06, HD-11a, FR-MDL-013 |
| SA-M1.4-03 (setup) | `ProviderGatewayTest.gateway(...)` and `RagPipelineTest` setup | Provider calls were always allowed. | The setup sets `cloudEnabled=true`, because these tests exercise Mockito doubles. The gate itself is covered by `CloudProviderGateTest` (disabled by default, 0 attempts, AUDIT entry, daily budget) and `CloudProviderDisabledApiTest` (503 `PROVIDER_DISABLED`, no interaction with any provider or retrieval mock). | FR-MDL-013 |
| SA-M1.4-04 | `chat-ui app.spec.ts` `should render title` | `h1` contains `Hello, chat-ui`, a scaffold title. The application has rendered `Chat Interface` since before the baseline, so this assertion could never pass. | `h1` contains `Chat Interface`, the title the application renders. | DEF-022, M1.4 plan §3 |
| SA-M1.4-05 (repair) | `chat-ui app.spec.ts` `should create the app` and `should render title` | Both failed with `No provider found for _HttpClient`: the spec did not provide HTTP. | The spec provides `provideHttpClient()` and `provideHttpClientTesting()` (`HttpTestingController.verify()` after each test). No assertion was removed. | DEF-022, M1.4 plan §3 |
| SA-M1.4-06 (setup) | Hermetic `application-test.properties` (demorag) | No `rag.security.*` keys. | `rag.security.enabled=false`, so that the existing hermetic API tests keep working without keys. The production defaults (enabled, keys required, at least 24 characters, loopback-only when disabled) are verified with the protection enabled by `SecurityConfigurationTest`, `ApiKeyProtectionTest`, `ApiRateLimitTest`, `ApiKeyFilterTest` and `CorsConfiguredOriginsTest`, and end to end by the README smoke. | HD-11a |
| SA-M1.4-07 (setup) | Hermetic `application-test.properties` (both services) | No cloud gate. | `rag.provider.cloud-enabled=true` and `rag.ingestion.provider.cloud-enabled=true`, for the doubles only. The real clients are excluded and egress is blocked. The packaged defaults (`false`) are asserted by `CloudProviderGateTest`, `CloudEmbeddingGateTest` and the README smoke. | FR-MDL-013 |

Test infrastructure:
- `InMemoryIngestionStore` (test double) now also records the metadata JSON it receives (`metadataWritten`). This is used by `SourceUriMetadataTest`; existing behaviour is unchanged.
- The two readiness tests point their unreachable datasource at `127.0.0.1:1`, an IP literal, so that the hermetic egress guard needs no allow-list entry for the hermetic database host.
