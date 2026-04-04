# Document Ingestion Pipeline — Design Spec
_Date: 2026-04-04_

## Overview

A REST-based document ingestion pipeline for a RAG (Retrieval-Augmented Generation) system built into the existing Spring Boot logging service. Accepts PDF and plain text uploads, parses and chunks them, generates vector embeddings via the OpenAI API, and persists chunks + vectors to PostgreSQL using pgvector.

---

## Architecture

Follows the hexagonal pattern mandated by CLAUDE.md for new features. All new code lives under `domain/ingestion` (domain logic + ports) and the corresponding adapters.

### Domain Ports (interfaces)

- `domain/ingestion/port/DocumentParser` — accepts raw bytes + MIME type, returns extracted plain text
- `domain/ingestion/port/EmbeddingPort` — accepts a list of text strings, returns a list of `float[]` vectors
- `domain/ingestion/port/DocumentChunkStore` — persists a list of `DocumentChunk` domain objects

### Domain Objects

- `domain/ingestion/DocumentChunk` — value object: `(documentId, chunkIndex, text, float[] embedding)`
- `domain/ingestion/DocumentIngestionService` — orchestrates: parse → chunk → embed → store
- `domain/ingestion/ChunkingStrategy` — splits text on paragraph breaks (`\n\n`) with a max-token fallback

### Adapters

| Adapter | Package | Purpose |
|---|---|---|
| `DocumentIngestionController` | `adapter/in/http` | Multipart REST endpoint, JWT-protected |
| `PdfDocumentParser` | `adapter/out/parser` | Apache PDFBox PDF extraction |
| `PlainTextDocumentParser` | `adapter/out/parser` | UTF-8 plain text reader |
| `OpenAiEmbeddingAdapter` | `adapter/out/embedding` | Calls OpenAI embeddings API via `RestClient` |
| `DocumentChunkJpaAdapter` | `adapter/out/persistence` | Spring Data JPA implementation of `DocumentChunkStore` |

### Supporting

- `entity/DocumentChunkEntity` — JPA entity with `vector` column (pgvector)
- `src/main/resources/db/migration/V1__create_document_chunks.sql` — Flyway migration: enables pgvector extension, creates `document_chunks` table

---

## Data Flow

```
HTTP POST /api/documents/ingest (multipart/form-data)
  │
  ▼
DocumentIngestionController
  │  validates MIME type + extension; extracts bytes
  ▼
DocumentIngestionService (domain)
  │
  ├─ 1. DocumentParser.parse(bytes, mimeType) → String fullText
  │       └─ routes to PdfDocumentParser or PlainTextDocumentParser
  │
  ├─ 2. ChunkingStrategy.chunk(fullText) → List<String>
  │       └─ splits on paragraph breaks (\n\n), falls back to max-token size
  │
  ├─ 3. EmbeddingPort.embed(chunks) → List<float[]>
  │       └─ OpenAiEmbeddingAdapter — single batched request to OpenAI
  │
  ├─ 4. builds List<DocumentChunk> pairing each chunk with its vector
  │
  └─ 5. DocumentChunkStore.saveAll(chunks) → persisted to PostgreSQL
```

**Response:** `202 Accepted`
```json
{ "documentId": "<uuid>", "chunksCreated": 12 }
```

A UUID `documentId` is generated per upload to group all chunks from one file.

---

## Configuration

All tunable values in `application.properties`:

```properties
# Chunking
ingestion.chunk.max-tokens=500
ingestion.chunk.overlap-tokens=50

# OpenAI
openai.api-key=${OPENAI_API_KEY}

# File upload limits
spring.servlet.multipart.max-file-size=10MB
spring.servlet.multipart.max-request-size=10MB
```

The OpenAI API key is never hardcoded — read from an environment variable.

---

## Validation & Error Handling

### Input Validation (controller layer)

- Allowed MIME types: `application/pdf`, `text/plain`
- Allowed extensions: `.pdf`, `.txt`
- Files exceeding the configured max size are rejected by Spring automatically (`413 Payload Too Large`)
- Invalid types are rejected before reaching the domain (`415 Unsupported Media Type`)

### Domain Exceptions

All registered in the existing `GlobalExceptionHandler` (`@RestControllerAdvice`).

| Exception | Trigger | HTTP Status |
|---|---|---|
| `UnsupportedDocumentTypeException` | MIME type not in allowed list | `415 Unsupported Media Type` |
| `DocumentParseException` | File extraction fails (corrupt, unreadable) | `422 Unprocessable Entity` |
| `EmbeddingException` | OpenAI API call fails or returns error | `502 Bad Gateway` |

---

## Testing

### Unit Tests

| Test class | What it verifies |
|---|---|
| `DocumentIngestionServiceTest` | All three ports called in correct order with correct arguments (all mocked) |
| `ChunkingStrategyTest` | Paragraph splitting, max-token fallback, overlap — pure logic, no mocks |
| `PdfDocumentParserTest` | Extracts text from a small PDF test fixture |
| `PlainTextDocumentParserTest` | Reads UTF-8 text fixture correctly |
| `OpenAiEmbeddingAdapterTest` | Mocks `RestClient`; asserts correct request body and `float[]` response mapping |

### Integration Tests (maven-failsafe, suffix `IT`)

| Test class | What it verifies |
|---|---|
| `DocumentIngestionIT` | Uploads real PDF and plain text against running app + real PostgreSQL; asserts chunks and vectors are persisted |

---

## Dependencies to Add

- `org.apache.pdfbox:pdfbox` — PDF text extraction
- `pgvector` Spring/JPA support (via `com.pgvector:pgvector` or native `vector` type mapping)
- pgvector PostgreSQL extension enabled via Flyway migration
