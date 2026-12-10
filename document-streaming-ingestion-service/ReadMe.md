# Document Streaming Ingestion Service

Spring Boot + Apache Camel service for ingesting documents into the RAG knowledge base. It watches an input folder, extracts text, chunks content, generates Gemini embeddings, and stores document chunks in PostgreSQL with pgvector.

## Supported Formats

The Camel route currently picks up:

- PDF (`.pdf`)
- DOCX (`.docx`)
- XLSX (`.xlsx`)
- plain text (`.txt`)
- Markdown (`.md`, `.markdown`)

Markdown and text files are read as UTF-8 text. PDF, DOCX, and XLSX are parsed with Apache PDFBox and Apache POI.

## Runtime Flow

```text
input folder
  -> Apache Camel file route
  -> StreamingDocumentProcessor
  -> StreamingChunkingService
  -> EmbeddingService
  -> PostgreSQL document_master + document_chunks
  -> archive or failure folder
```

## Configuration

Set credentials through environment variables or a local `.env` file. Do not commit real keys.

```bash
GOOGLE_API_KEY=your-gemini-api-key
DB_USERNAME=rag_ingest
DB_PASSWORD=   # required, no default: the RAG_INGEST_PASSWORD chosen for the root database
# Optional: RAG_DB_URL=jdbc:postgresql://127.0.0.1:55432/rag_studio (default)
```

`DB_PASSWORD` is required and has no default. The service connects as the least-privilege runtime role
`rag_ingest` to the root development database; it validates the schema at startup and never creates or
migrates it. Set `document.polling.enabled=false` to start the service without the file poller.

Important settings in `src/main/resources/application.properties`:

```properties
document.input.path=./input
document.archive.path=./archive
document.failure.path=./failure
document.poll-interval=5000

embedding.dimension=3072
embedding.gemini.api-key=${GOOGLE_API_KEY}
embedding.gemini.api-url=https://generativelanguage.googleapis.com/v1beta/models/gemini-embedding-001:embedContent
```

## Database

The database is no longer started from this module. The former `docker-compose.yaml` and `init.sql`
are retired (kept only as synthetic test fixtures under
`database-migrations/src/test/resources/legacy-fixtures/`). Use the root development database:

```bash
# from the repository root, after copying .env.example to .env and setting the passwords
scripts/db/up.sh
./mvnw -pl database-migrations -am package -DskipTests
scripts/db/rag-db.sh migrate
```

See `docs/database/README.md` for Windows and Linux instructions, roles and the migration runbook.
Embeddings are stored as `vector(3072)`; nearest-neighbour search uses the cosine HNSW index on the
`halfvec(3072)` expression followed by an exact full-precision cosine rerank.

## Running

From this module directory:

```bash
mvn spring-boot:run
```

The service will watch `./input` and move processed files to `./archive` or `./failure`.

## Ingesting Synthetic Markdown Documents

From the repository root, copy the synthetic Markdown corpus into the input folder:

```powershell
Copy-Item synthetic-data\documents\*.md document-streaming-ingestion-service\input\
```

On macOS/Linux:

```bash
cp synthetic-data/documents/*.md document-streaming-ingestion-service/input/
```

The route accepts `.md` and `.markdown`, so the synthetic corpus can be ingested without conversion to PDF or DOCX.

## Tests

Run all tests from the repository root (Java 21 only, see the root README):

```bash
./mvnw -B clean verify        # Windows: .\mvnw.cmd -B clean verify
```

Tests are hermetic: `.env` is never loaded, model providers are mocked and name resolution of provider
hosts is denied, and the file polling route is not registered.

The tests include coverage for chunking and Markdown/text extraction.

## Operational Notes

- Duplicate filenames are rejected to prevent accidental re-ingestion.
- Successfully processed files are archived.
- Failed files are moved to the failure folder.
- Text and Markdown files stream directly as UTF-8.
- PDF/DOCX/XLSX memory behavior depends on parser internals, so benchmark before making strict memory claims.