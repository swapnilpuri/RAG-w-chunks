# RAG Pipeline with Apache Camel, pgvector, Gemini, and Angular

This repository demonstrates a full Retrieval-Augmented Generation (RAG) application built as a multi-module project. It includes a document ingestion service, a RAG query API, PostgreSQL vector storage with pgvector, and an Angular chat UI.

The project is designed for developers who want to understand how the parts of a RAG system fit together beyond a simple LLM API call: document ingestion, parsing, chunking, embedding, vector indexing, retrieval, prompt grounding, response generation, and a usable frontend.

## What This Project Shows

- File-based document ingestion with Apache Camel
- Text extraction from PDF, DOCX, XLSX, and text-like content
- Chunking with overlap and boundary-aware splitting
- Gemini embeddings using `gemini-embedding-001`
- PostgreSQL + pgvector storage with 3072-dimensional vectors
- HNSW vector index using inner-product search
- Basic and enhanced RAG retrieval flows
- Adjacent chunk enrichment for better context continuity
- Grounded answer generation with Google Gemini
- Angular chat UI connected to the Spring Boot RAG API

## Architecture

```text
                         Document Ingestion

  Input folder
      |
      v
  Apache Camel file route
      |
      v
  StreamingDocumentProcessor
      |
      v
  StreamingChunkingService
      |
      v
  Gemini EmbeddingService
      |
      v
  PostgreSQL + pgvector
  document_master + document_chunks


                         Query and Retrieval

  Angular Chat UI
      |
      v
  RagController
      |
      v
  Query embedding
      |
      v
  pgvector similarity search
      |
      v
  Context builder
      |
      v
  Gemini chat model
      |
      v
  Grounded response
```

## Modules

```text
pom.xml                      root reactor (Java 21, Enforcer: JDK, dependency targets, duplicate classes)
compose.yaml                 development database (PostgreSQL 17 + pgvector 1.0.0, loopback only)
scripts/db/                  preflight, start, migrate (rag-db.sh), compose smoke test
scripts/ci/                  CI gates and their self-tests

database-migrations/         the only schema owner (Flyway db/rag-migrations, command-line jar)

document-streaming-ingestion-service/
  src/main/java/com/learning/rag/
    route/DocumentIngestionRoute.java          Camel file route
    ingestion/IngestionPipeline.java           two-pass, staged, atomic publication
    ingestion/IngestionInstanceLock.java       single-instance ownership
    processor/DocumentSafetyInspector.java     size, decompression and content-type limits
    processor/StreamingDocumentProcessor.java  PDF, DOCX, XLSX, TXT, Markdown extraction
    service/StreamingChunkingService.java

demorag/                     RAG API
  src/main/java/com/rag/learning/demorag/
    controller/RagController.java              /api/rag/v1
    config/ApiKeyFilter.java                   API keys, rate limit, daily budget
    service/RagPipeline.java                   embed, retrieve, assemble, generate
    service/ChunkRetrievalService.java         two-stage cosine retrieval
    service/ProviderGateway.java               provider gate, circuit breaker, budget

chat-ui/                     Angular 20 chat client
synthetic-data/              synthetic corpus and evaluation sets
docs/                        requirements, architecture, database, API and milestone records
```

## Key Design Choices

### 1. Separate Ingestion and Query Services

The project separates document ingestion from the query API:

- `document-streaming-ingestion-service` watches an input folder, extracts text, chunks documents, creates embeddings, and stores them.
- `demorag` serves the RAG API and focuses on retrieval, prompt construction, and answer generation.

This keeps the architecture closer to a real-world RAG system where ingestion and query workloads often scale differently.

### 2. Chunk-Oriented Document Processing

Documents are split into overlapping chunks before embedding. The current defaults are:

- Chunk size: `1000` characters
- Chunk overlap: `200` characters
- Buffer size: `8192`

Chunking improves retrieval precision because the vector search can match the most relevant document sections instead of searching only at whole-document level.

### 3. pgvector for Retrieval

Embeddings are stored in PostgreSQL 17 with pgvector 1.0.0, at full precision:

```sql
embedding vector(3072)
```

The schema belongs to the `database-migrations` module (Flyway, `db/rag-migrations`). The approximate index is an
HNSW index over a half-precision cast, because a 3072-dimension `vector` exceeds the HNSW limit:

```sql
CREATE INDEX ... ON document_chunks
USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops);
```

Retrieval uses **cosine distance** (`<=>`) in two stages: stage 1 takes candidates from the half-precision index,
and stage 2 reranks them exactly on the full-precision column. When the index is missing or not valid, the service
uses the exact path. See [ADR-0001](docs/architecture/decisions/ADR-0001-central-migrations-and-two-stage-retrieval.md).

### 4. Enhanced Retrieval With Adjacent Chunks

The enhanced RAG service starts with the top matching chunks, then optionally fetches neighboring chunks from the same source document. This helps preserve context when a relevant answer spans chunk boundaries.

The enhanced flow includes:

- Query embedding
- Top-K vector search
- Similarity threshold filtering
- Previous/next chunk enrichment
- Deduplication
- Context length control
- Prompt grounding

### 5. Prompt Grounding

The system prompt instructs the model to answer only from retrieved context:

```text
You are a helpful and professional assistant. Your task is to answer the user's question based ONLY on the provided context.
If the context does not contain the answer, state clearly that the answer cannot be found in the provided documents.
Do not use any external knowledge.
```

This is important for reducing hallucination and making out-of-scope behavior testable.

## Prerequisites

- Java 21 exactly. The build enforces `[21,22)`.
- The included Maven wrapper (`mvnw` / `mvnw.cmd`), or Maven 3.9+.
- Node.js 22.12+ or 24 LTS, and npm, for the Angular UI.
- Docker with Compose v2.
- A Bash shell to run `scripts/`. On Windows, use Git Bash.
- A Google Gemini API key. You need it only when you enable cloud provider calls (see Configuration).

## Configuration

Do not commit real credentials. Use environment variables, or a local `.env` file. `.env` is git-ignored;
start from the root `.env.example`.

| Variable | Used by | Notes |
|---|---|---|
| `RAG_DB_ADMIN_PASSWORD`, `RAG_MIGRATOR_PASSWORD`, `RAG_INGEST_PASSWORD`, `RAG_READER_PASSWORD` | compose, migrations | Required. Use four distinct values. Compose refuses to start without them. |
| `RAG_DB_PORT` | compose, services | Optional. The default is `55432`. Compose binds it to `127.0.0.1` only. |
| `DB_PASSWORD` | services | The ingestion service uses the `RAG_INGEST_PASSWORD` value. The RAG API uses the `RAG_READER_PASSWORD` value. |
| `RAG_SECURITY_API_KEYS` | RAG API | One or more comma-separated client keys, each at least 24 characters. Required unless you run the `dev` profile. |
| `GOOGLE_API_KEY` | both services | The Gemini key. It is used only when cloud provider calls are enabled. |

**Secure defaults (M1.4).**
- Both services listen on `127.0.0.1` only.
- The RAG API requires an `X-API-Key` header on `/api/**` and on `/actuator/**`. Only the exact health probes are exempt: `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` and `/api/rag/v1/health`. CORS preflights from a browser are answered without a key.
  - A request path with percent-encoding, `;` parameters, `.` or `..` segments, `//` or a backslash always needs a key, whatever it resolves to, and counts as a question call.
  - The actuator must be served on the main port: a separate `management.server.port` is refused at startup.
  - Each key has a request rate limit (60 per minute) and a daily question budget (500 per day). Exceeding either returns `429` with a `Retry-After` header.
  - The rate limit and both daily budgets are counted in memory by each running instance. They restart from zero when the service restarts, and each instance counts separately, so run a single instance (see `docs/milestones/M1.4/G1_CORRECTIONS.md` §4).
- Cloud provider calls are **disabled** in both services (`rag.provider.cloud-enabled=false`, `rag.ingestion.provider.cloud-enabled=false`). While they are disabled, the RAG API answers questions with `503 PROVIDER_DISABLED`, and ingested files fail with `PROVIDER_DISABLED`, which you can retry later.
  - To enable cloud calls, set the property to `true`, for example `RAG_PROVIDER_CLOUD_ENABLED=true`. The service then writes an `AUDIT cloud-provider-usage ENABLED` log entry at startup. A daily provider call budget also applies (`rag.provider.daily-call-budget`).
- The `dev` profile (`SPRING_PROFILES_ACTIVE=dev`) turns API keys off. It is accepted only on a loopback listener.
- Logs record counts, codes and timings. They never record questions, document text or answers.
- Uploaded documents are inspected before parsing. Oversized files, decompression bombs and files whose content does not match their extension are refused with a reason code. The limits are `rag.ingestion.safety.*`.

## Database Setup

The root `compose.yaml` runs the development database. Containers never migrate: the migration is an explicit
step. Full details, including PowerShell equivalents and recovery, are in [docs/database/README.md](docs/database/README.md).

> The legacy volume `document-streaming-ingestion-service_postgres_data` and the container `pgvector-db` are
> protected. Nothing in this repository uses them. Do not point `RAG_DB_URL` at them.

With the four `RAG_*_PASSWORD` values set (exported in your shell, or in `.env`), run from the repository root:

<!-- readme-smoke: run -->
```bash
bash scripts/db/up.sh                                        # preflight, start, wait until healthy
./mvnw -B -pl database-migrations -am package -DskipTests    # builds the migration command line once
bash scripts/db/rag-db.sh migrate                            # explicit migration
bash scripts/db/rag-db.sh validate                           # Flyway validation plus catalog conformance
```

## Build and Test

The root Maven wrapper is the authoritative entry point. It pins Maven 3.9.12 and verifies the downloaded
distribution against a SHA-256 checksum. Maven Enforcer stops the build in `validate` on any JDK other than 21. It
also stops the build on dependency versions other than the approved ones, and on duplicate classes.

```bash
./mvnw -B clean verify          # Windows: .\mvnw.cmd -B clean verify
```

Tests are hermetic. They never load a `.env`, never call a model provider and never start the file poller. The
database integration tests run in disposable containers: `bash scripts/ci/run-db-integration-tests.sh`.

To build and test the Angular UI:

```bash
cd chat-ui
npm ci
npm run build
npx ng test --watch=false --browsers=ChromeHeadless
```

## Running the Application

Build the services once, then start the RAG API against the migrated database. `DB_PASSWORD` is the reader
password:

<!-- readme-smoke: run -->
```bash
./mvnw -B -pl demorag,document-streaming-ingestion-service -am package -DskipTests
```

<!-- readme-smoke: background -->
```bash
DB_PASSWORD="$RAG_READER_PASSWORD" java -jar demorag/target/demorag-0.0.1-SNAPSHOT.jar
```

The RAG API listens on `http://127.0.0.1:8081`. Check it:

<!-- readme-smoke: check -->
```bash
curl -fsS http://127.0.0.1:8081/actuator/health/readiness                        # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' "http://127.0.0.1:8081/api/rag/v1/ask?query=hello"   # 401: no API key
curl -s -H "X-API-Key: $RAG_SECURITY_API_KEYS" "http://127.0.0.1:8081/api/rag/v1/ask?query=hello"
# 503 PROVIDER_DISABLED until cloud provider calls are enabled
```

Start the ingestion service in a second shell. `DB_PASSWORD` is the ingest password:

```bash
DB_PASSWORD="$RAG_INGEST_PASSWORD" java -jar document-streaming-ingestion-service/target/document-streaming-ingestion-service-0.0.1-SNAPSHOT.jar
```

Run the Angular UI on `http://localhost:4200`. Use the `dev` profile for the API, or set `apiKey` in
`chat-ui/src/environments/environment.ts`. A key placed there is visible to every browser user, so treat it as
a client identifier, not a secret.

```bash
cd chat-ui
npm start
```

Health, readiness and metrics:

| Endpoint | Purpose |
|---|---|
| `/actuator/health/liveness` | The process is alive. Independent of the database. |
| `/actuator/health/readiness` | `DOWN` while the database is unreachable. |
| `/actuator/prometheus` | Request, error and latency metrics: `http_server_requests_*`, and `rag_ingestion_files_total` / `rag_ingestion_duration_*` for ingestion. The RAG API requires an API key here. |

The ingestion service listens on `127.0.0.1:8082`.

## Ingesting Documents

Place supported documents in the ingestion input folder (`document.input.path`, default `./input` relative to the
ingestion service's working directory). The Camel route then:

1. Picks up each file once, under the single-instance ingestion lock.
2. Inspects the file. It refuses oversized files, decompression bombs and mislabelled files with a reason code.
3. Extracts the text and computes a canonical content hash. If identical content was already ingested, the file is skipped.
4. Splits the text into chunks, embeds them, and writes them to a staged (`PENDING`) document.
5. Publishes the document atomically, and moves the file to `archive`.
6. Moves the file to `failure` if any step fails, with a classified reason code in `ingestion_jobs`. Staged chunks are discarded.

Supported types: PDF, DOCX, XLSX, TXT and Markdown (`.md`, `.markdown`).

## API Reference

The contract is [docs/api/rag-v1.openapi.yaml](docs/api/rag-v1.openapi.yaml). Every `/api/rag/v1/ask*` request
needs the `X-API-Key` header, unless the `dev` profile is active. Errors are RFC 7807 problem details with a stable
`errorCode` and a `correlationId`.

### Health Check

```http
GET http://127.0.0.1:8081/api/rag/v1/health
```

### Ask (basic or enhanced)

```bash
curl -G "http://127.0.0.1:8081/api/rag/v1/ask" -H "X-API-Key: $RAG_SECURITY_API_KEYS" \
  --data-urlencode "query=What is the settlement cut-off time?"
curl -G "http://127.0.0.1:8081/api/rag/v1/ask-enhanced" -H "X-API-Key: $RAG_SECURITY_API_KEYS" \
  --data-urlencode "query=Summarise the credit risk controls"
```

```http
POST http://127.0.0.1:8081/api/rag/v1/ask
Content-Type: application/json
X-API-Key: <key>

{ "query": "What is the settlement cut-off time?", "enhanced": true }
```

The response carries `status`: `ANSWERED`, or `NO_EVIDENCE` when no relevant document was found. `NO_EVIDENCE` is
a deterministic abstention, not an error. The response also carries `strategyId`, `correlationId` and `sources`.

## Sample Questions

The repository includes sample question sets for validating retrieval and grounding behavior:

- `SampleQuestions.md`
- `SampleQuestions2.md`

Good test categories include:

- Single-document factual questions
- Cross-document questions
- Summary questions
- Out-of-scope questions that should not be answered from general model knowledge

Example:

```text
Question: Which team owns the payment gateway, and where do I ask for support?
Expected source: synthetic-data/documents/app-a-payment-gateway.md
```

Out-of-scope example:

```text
Question: How do you implement OAuth 2.0 authentication in a microservices architecture?
Expected behavior: The answer should state that the information is not available in the provided documents.
```

## Synthetic Data and Evaluation Direction

This project includes a repeatable synthetic RAG evaluation corpus:

```text
synthetic-data/
  documents/
  evaluation/
    questions.jsonl
```

Each evaluation record can capture:

```json
{
  "id": "app-a-001",
  "question": "What payment methods does AppA Payment Gateway support?",
  "expected_source": "AppA_PaymentGateway.docx",
  "expected_answer_contains": ["credit card", "UPI", "net banking"],
  "should_answer": true,
  "difficulty": "easy",
  "category": "single-document"
}
```

This makes the project stronger as a portfolio piece because it demonstrates not only RAG implementation, but also evaluation thinking: source correctness, hallucination checks, latency, and answer grounding.

## Testing Strategy

The Java project includes:

- Spring Boot context-load tests for both services
- Unit tests for regular chunking
- Unit tests for streaming chunking

Recommended next tests:

- Retrieval query tests against a controlled pgvector dataset
- Controller tests for `/api/rag/v1/ask`
- Out-of-scope query tests
- Synthetic evaluation runner for repeatable RAG quality checks
- Angular component/service tests with mocked API responses

## Performance Notes

This project uses a chunk-oriented ingestion flow to avoid holding all chunks and embeddings in memory at once. Exact memory usage depends on file type and parser behavior:

- TXT can be streamed directly.
- PDF text is extracted page-by-page, but PDFBox still manages the PDF document internally.
- DOCX and XLSX parsing may involve library-level in-memory structures.

For a blog post or benchmark, prefer measured claims such as:

- file size
- number of pages/rows
- chunk count
- ingestion time
- peak heap usage
- query latency

## Troubleshooting

### No Chunks Retrieved

Check that chunks exist and have embeddings:

```sql
SELECT COUNT(*) FROM document_chunks WHERE embedding IS NOT NULL;
```

Lower the similarity threshold temporarily:

```properties
rag.retrieval.similarity-threshold=0.1
```

### Embedding Dimension Errors

Make sure these values are aligned:

- `embedding.dimension=3072`
- `spring.ai.vectorstore.pgvector.dimensions=3072`
- `document_chunks.embedding vector(3072)`
- the `SchemaContract` and the `database-migrations` baseline (both are checked at startup)

### Slow Similarity Search

Verify the HNSW index exists:

```sql
\d document_chunks
```

Confirm query plans:

```sql
EXPLAIN ANALYZE
SELECT *
FROM document_chunks
ORDER BY (embedding::halfvec(3072)) <=> '[...]'::halfvec(3072)
LIMIT 5;
```

### UI Cannot Reach Backend

Confirm the RAG API is running:

```text
http://127.0.0.1:8081/api/rag/v1/health
```

Confirm the Angular environment points to:

```typescript
apiUrl: 'http://localhost:8081'
```

## Blog Post Outline

This project can support a strong technical blog post:

1. The problem: why naive LLM chat fails on private documents.
2. The architecture: ingestion service, vector database, query service, UI.
3. Document ingestion with Apache Camel.
4. Chunking strategy and overlap tradeoffs.
5. Embeddings and pgvector schema design.
6. Basic retrieval vs enhanced retrieval.
7. Prompt grounding and out-of-scope behavior.
8. Lessons learned from document formats and memory behavior.
9. How synthetic data can evaluate a RAG pipeline.
10. Roadmap: reranking, hybrid search, citations, evaluation runner, auth.

## Roadmap

- Add response citations with source filenames and chunk indexes
- Add a formal synthetic evaluation runner
- Add hybrid search with keyword + vector retrieval
- Add reranking after initial retrieval
- Add document upload API
- Add authentication and authorization
- Add document versioning
- Add observability for ingestion and query latency
- Add UI display for sources and retrieval metadata

## Engineering Standards and Contributing

- [AGENTS.md](AGENTS.md) and [CLAUDE.md](CLAUDE.md): rules for every contributor, human or agent (protected data, approvals, no merges by agents).
- [Engineering standards](docs/engineering/ENGINEERING_STANDARDS.md), [testing standards](docs/engineering/TESTING_STANDARDS.md), [quality gates](docs/engineering/QUALITY_GATES.md) and the [definition of done](docs/engineering/DEFINITION_OF_DONE.md).
- [Security architecture](docs/engineering/SECURITY_ARCHITECTURE.md), [threat model](docs/engineering/THREAT_MODEL.md) and [migration conventions](docs/engineering/MIGRATION_CONVENTIONS.md).
- Architecture decisions are recorded as ADRs in [docs/architecture/decisions](docs/architecture/decisions/), starting from the [ADR template](docs/architecture/decisions/ADR-TEMPLATE.md).

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.

## Acknowledgments

- Spring Boot
- Spring AI
- Apache Camel
- PostgreSQL and pgvector
- Google Gemini
- Apache PDFBox
- Apache POI
- Angular
