# Superseded test assertions (Batch 2B)

Batch 2A (SEC-004a) pinned the pre-Batch-2B behaviour so that the framework upgrade could be shown to change nothing. Batch 2B is authorised to change some of that behaviour: HD-06 changes the API errors, DEF-011 the Camel file handling, and DEF-013/DEF-014 the error path.

The assertions below were therefore **replaced, not removed**. Each one has a stronger successor, and no test was skipped, disabled or weakened.

Method-level comparison against `a5227aa`:
- 7 test methods were renamed or replaced;
- 0 test classes were removed;
- the totals grew from 149 to 218 unit tests and from 60 to 78 DB ITs.

| Test (baseline method) | Baseline assertion | Successor | Authority |
|---|---|---|---|
| `RagApiContractTest.getAskReturnsTheFourBasicFields` | GET ask returns exactly four keys | `getAskReturnsTheOriginalFieldsPlusTheAdditiveOnes`: the four keys keep their names and types; `status`, `strategyId`, `correlationId` and `sources` are additive | HD-06, DEF-019, AC-M1.3-06 |
| `RagApiContractTest.getAskWithoutQueryStillUsesTheDefaultQuery` | a missing `query` used the default "What is RAG?" | `getAskWithoutAQueryIsA400AndCallsNothing` | HD-06, DEF-019 (400 on a missing query) |
| `RagApiContractTest.postAskWithAnEmptyQueryIsRejectedWithTheExistingBody` | body `{"error":"Query cannot be empty"}` | `anEmptyQueryIsAProblemDetailThatKeepsTheLegacyFields`: RFC 7807 body that keeps `error` and has `message` "Query cannot be empty" | HD-06, SEC-009 |
| `RagApiContractTest.aServiceFailureKeepsTheExisting500Body` | the 500 body carried the exception message | `anUnexpectedFailureIsAnInternalErrorWithoutTheExceptionMessage` and `everyErrorCodeMapsToItsDocumentedStatusAsAProblemDetail` | HD-06, SEC-009, AC-M1.3-01 |
| `RagApiContractTest.malformedJsonIsStillABadRequest` | 400 | `malformedJsonIsAnInvalidRequest`: 400 with `errorCode` `INVALID_REQUEST` | HD-06 |
| `RagApiContractTest.getAskEnhancedAddsTheFeaturesObject` | `features` present | `getAskEnhancedKeepsTheFeaturesObject` (same assertion, plus the additive fields) | AC-M1.3-06 |
| `CamelRouteCompatibilityTest.successAndFailurePathsLeaveTheSameFilesAsTheBaseline` | the end state included `input/inprogress/.camel/good.txt` and `…/broken.md` (the DEF-011 copies) | `eachInputFileIsMovedToExactlyOneArchiveOrFailureFile`: end state `archive/good.txt`, `failure/broken.md` and the ignored input only; and `manyInputsGiveExactlyOneOutputEachAndNeverOverwrite` (AC-M1.2-05) | DEF-011 |
| `CamelRouteCompatibilityTest.routesAndFileConsumerOptionsAreUnchanged` (same name) | consumer options as before | the consumer now has `move=${header.RagFinalPath}` and a `moveFailed` safety net; the other options are unchanged | DEF-011 |
| `RetrievalCorrectnessIT.anInvalidQueryEmbeddingIsAClassifiedErrorNotAnEmptyAnswer` | the error went to the chat model in a prompt ("I encountered an error … EMBEDDING_DIMENSION_MISMATCH") | `anInvalidQueryEmbeddingIsAClassifiedErrorNotAnEmptyAnswerAndCallsNoModel`: `RagPipelineException` `EMBEDDING_FAILURE`, `verifyNoInteractions(chatModel)` | DEF-013, DEF-014, AC-M1.3-02 |
| `RetrievalCorrectnessIT.aMissingAnnIndexFallsBackToTheExactPath…AndDatabaseFailuresPropagate` (same name) | a database failure produced an error prompt | the database failure is a classified `RagPipelineException`, and no model is called | DEF-013, AC-M1.3-02 |

## Review corrections (REV-B2B-01..09)

The consolidated independent review explicitly required these behaviour changes. One assertion was superseded as a result, again **replaced, not removed**. Every other existing test is unchanged and passes.

| Test (Batch 2B method) | Superseded assertion | Successor | Authority |
|---|---|---|---|
| `ConfigurationKeyGuardTest.environmentVariablesAndSystemPropertiesAreNotChecked` (demorag and ingestion) | JVM system properties and environment variables were not checked | `jvmSystemPropertiesAreChecked`, `aMisspeltJvmSystemPropertyFailsStartup` / `aRetiredJvmSystemPropertyFailsStartup`, `ownedEnvironmentVariablesAreCheckedWithRelaxedBinding`, `unrelatedEnvironmentVariablesAreNeverRejected` and `commandLineArgumentsAreChecked`. The original example (`rag.it.report.dir` as a system property) is still accepted, because `rag.it.*` is the reserved test-harness namespace. | REV-B2B-06, DEF-021 |

`IngestionStore.publish` and `finishJob` were replaced by `publishAndComplete` and `completeAsDuplicate` (REV-B2B-01). The tests that used them through the pipeline keep their assertions.

