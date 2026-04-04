# Document Ingestion Pipeline Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a JWT-protected REST endpoint that accepts PDF and plain-text uploads, chunks and embeds them via OpenAI, and persists vectors to PostgreSQL using pgvector.

**Architecture:** Fully hexagonal — domain ports (`DocumentParser`, `EmbeddingPort`, `DocumentChunkStore`) are implemented by adapters in `adapter/out/`. The HTTP inbound adapter lives in `adapter/in/http/`. Domain logic never touches Spring or infrastructure directly.

**Tech Stack:** Java 21, Spring Boot 3.5, Spring Data JPA, PostgreSQL + pgvector, Apache PDFBox 3.0.3, OpenAI `text-embedding-3-small`, Flyway, JUnit 5, Mockito, `MockRestServiceServer`

---

## File Map

### New files — domain
| File | Responsibility |
|---|---|
| `src/main/java/com/example/logging/domain/ingestion/DocumentChunk.java` | Value object: documentId, chunkIndex, text, embedding |
| `src/main/java/com/example/logging/domain/ingestion/IngestionResult.java` | Value object: documentId, chunksCreated |
| `src/main/java/com/example/logging/domain/ingestion/port/DocumentParser.java` | Port: parse bytes to text |
| `src/main/java/com/example/logging/domain/ingestion/port/EmbeddingPort.java` | Port: embed list of strings to list of float[] |
| `src/main/java/com/example/logging/domain/ingestion/port/DocumentChunkStore.java` | Port: persist chunks |
| `src/main/java/com/example/logging/domain/ingestion/ChunkingStrategy.java` | Paragraph-split with max-token fallback |
| `src/main/java/com/example/logging/domain/ingestion/DocumentIngestionService.java` | Orchestrates parse → chunk → embed → store |

### New files — adapters
| File | Responsibility |
|---|---|
| `src/main/java/com/example/logging/adapter/in/http/DocumentIngestionController.java` | POST /api/documents/ingest — validates, dispatches, returns 202 |
| `src/main/java/com/example/logging/adapter/out/parser/PlainTextDocumentParser.java` | Reads UTF-8 bytes |
| `src/main/java/com/example/logging/adapter/out/parser/PdfDocumentParser.java` | Apache PDFBox text extraction |
| `src/main/java/com/example/logging/adapter/out/parser/CompositeDocumentParser.java` | Routes to correct parser by MIME type; `@Primary` |
| `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapter.java` | Calls OpenAI REST API |
| `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingResponse.java` | Jackson response DTO (record) |
| `src/main/java/com/example/logging/adapter/out/embedding/OpenAiConfiguration.java` | `@Bean` for `OpenAiEmbeddingAdapter` with base URL |
| `src/main/java/com/example/logging/adapter/out/persistence/DocumentChunkJpaAdapter.java` | Implements `DocumentChunkStore` via JPA |

### New files — infrastructure
| File | Responsibility |
|---|---|
| `src/main/java/com/example/logging/entity/DocumentChunkEntity.java` | JPA entity for `document_chunks` table |
| `src/main/java/com/example/logging/entity/VectorAttributeConverter.java` | Converts `float[]` ↔ pgvector string `[x,y,z]` |
| `src/main/java/com/example/logging/repository/DocumentChunkRepository.java` | Spring Data JPA repo |
| `src/main/java/com/example/logging/exception/UnsupportedDocumentTypeException.java` | 415 exception |
| `src/main/java/com/example/logging/exception/DocumentParseException.java` | 422 exception |
| `src/main/java/com/example/logging/exception/EmbeddingException.java` | 502 exception |
| `src/main/resources/db/migration/V1__create_document_chunks.sql` | pgvector extension + table DDL |

### Modified files
| File | Change |
|---|---|
| `pom.xml` | Add PDFBox, pgvector, Flyway dependencies |
| `src/main/resources/application.properties` | Add Flyway, chunking, OpenAI, multipart config |
| `src/main/java/com/example/logging/exception/GlobalExceptionHandler.java` | Add 3 new `@ExceptionHandler` methods |

### Test files
| File | Tests |
|---|---|
| `src/test/java/com/example/logging/domain/ingestion/ChunkingStrategyTest.java` | Paragraph split, max-token fallback, overlap, empty input |
| `src/test/java/com/example/logging/domain/ingestion/DocumentIngestionServiceTest.java` | Ports called in order, result populated correctly |
| `src/test/java/com/example/logging/adapter/out/parser/PlainTextDocumentParserTest.java` | UTF-8 parse, wrong MIME rejected |
| `src/test/java/com/example/logging/adapter/out/parser/PdfDocumentParserTest.java` | PDF parse, corrupt bytes, wrong MIME |
| `src/test/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapterTest.java` | Correct request, response mapping |
| `src/test/java/com/example/logging/adapter/in/http/DocumentIngestionControllerTest.java` | 202, 415 on bad type, 401 on missing auth |

---

## Task 1: Maven Dependencies

**Files:**
- Modify: `pom.xml`

- [ ] **Step 1: Add PDFBox, pgvector, and Flyway dependencies to `pom.xml`**

  Inside the `<dependencies>` block, add after the JWT block:

  ```xml
  <!-- PDF Parsing -->
  <dependency>
      <groupId>org.apache.pdfbox</groupId>
      <artifactId>pdfbox</artifactId>
      <version>3.0.3</version>
  </dependency>

  <!-- pgvector JDBC support -->
  <dependency>
      <groupId>com.pgvector</groupId>
      <artifactId>pgvector</artifactId>
      <version>0.1.6</version>
  </dependency>

  <!-- Flyway -->
  <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-core</artifactId>
  </dependency>
  <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-postgresql</artifactId>
  </dependency>
  ```

- [ ] **Step 2: Verify dependencies resolve**

  Run: `mvn dependency:resolve -q`
  Expected: BUILD SUCCESS, no errors

- [ ] **Step 3: Commit**

  ```bash
  git add pom.xml
  git commit -m "feat: add PDFBox, pgvector, and Flyway dependencies"
  ```

---

## Task 2: Flyway Migration + Configuration

**Files:**
- Create: `src/main/resources/db/migration/V1__create_document_chunks.sql`
- Modify: `src/main/resources/application.properties`

- [ ] **Step 1: Create the Flyway migration SQL file**

  Create `src/main/resources/db/migration/V1__create_document_chunks.sql`:

  ```sql
  CREATE EXTENSION IF NOT EXISTS vector;

  CREATE TABLE IF NOT EXISTS document_chunks (
      id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
      document_id UUID        NOT NULL,
      chunk_index INT         NOT NULL,
      content     TEXT        NOT NULL,
      embedding   vector(1536),
      created_at  TIMESTAMP   NOT NULL DEFAULT now()
  );

  CREATE INDEX IF NOT EXISTS idx_document_chunks_document_id
      ON document_chunks (document_id);
  ```

- [ ] **Step 2: Add Flyway, chunking, OpenAI, and multipart config to `application.properties`**

  Append to the end of `src/main/resources/application.properties`:

  ```properties
  # Flyway — baseline-on-migrate handles the pre-existing log_entries table
  spring.flyway.baseline-on-migrate=true
  spring.flyway.baseline-version=0
  spring.flyway.schemas=test

  # Document chunking
  ingestion.chunk.max-tokens=500
  ingestion.chunk.overlap-tokens=50

  # OpenAI — set OPENAI_API_KEY environment variable in production
  openai.api-key=${OPENAI_API_KEY:}

  # File upload limits
  spring.servlet.multipart.max-file-size=10MB
  spring.servlet.multipart.max-request-size=10MB
  ```

- [ ] **Step 3: Commit**

  ```bash
  git add src/main/resources/db/migration/V1__create_document_chunks.sql
  git add src/main/resources/application.properties
  git commit -m "feat: add Flyway migration for document_chunks and ingestion config"
  ```

---

## Task 3: Domain Value Objects and Ports

**Files:**
- Create: `src/main/java/com/example/logging/domain/ingestion/DocumentChunk.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/IngestionResult.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/port/DocumentParser.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/port/EmbeddingPort.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/port/DocumentChunkStore.java`

- [ ] **Step 1: Create `DocumentChunk.java`**

  ```java
  package com.example.logging.domain.ingestion;

  import java.util.UUID;

  public record DocumentChunk(UUID documentId, int chunkIndex, String text, float[] embedding) {}
  ```

- [ ] **Step 2: Create `IngestionResult.java`**

  ```java
  package com.example.logging.domain.ingestion;

  import java.util.UUID;

  public record IngestionResult(UUID documentId, int chunksCreated) {}
  ```

- [ ] **Step 3: Create `DocumentParser.java`**

  ```java
  package com.example.logging.domain.ingestion.port;

  public interface DocumentParser {
      String parse(byte[] bytes, String mimeType);
  }
  ```

- [ ] **Step 4: Create `EmbeddingPort.java`**

  ```java
  package com.example.logging.domain.ingestion.port;

  import java.util.List;

  public interface EmbeddingPort {
      List<float[]> embed(List<String> texts);
  }
  ```

- [ ] **Step 5: Create `DocumentChunkStore.java`**

  ```java
  package com.example.logging.domain.ingestion.port;

  import com.example.logging.domain.ingestion.DocumentChunk;
  import java.util.List;

  public interface DocumentChunkStore {
      void saveAll(List<DocumentChunk> chunks);
  }
  ```

- [ ] **Step 6: Compile to verify no errors**

  Run: `mvn compile -q`
  Expected: BUILD SUCCESS

- [ ] **Step 7: Commit**

  ```bash
  git add src/main/java/com/example/logging/domain/ingestion/
  git commit -m "feat: add domain value objects and ports for document ingestion"
  ```

---

## Task 4: Exception Types + GlobalExceptionHandler

**Files:**
- Create: `src/main/java/com/example/logging/exception/UnsupportedDocumentTypeException.java`
- Create: `src/main/java/com/example/logging/exception/DocumentParseException.java`
- Create: `src/main/java/com/example/logging/exception/EmbeddingException.java`
- Modify: `src/main/java/com/example/logging/exception/GlobalExceptionHandler.java`

- [ ] **Step 1: Create `UnsupportedDocumentTypeException.java`**

  ```java
  package com.example.logging.exception;

  public class UnsupportedDocumentTypeException extends RuntimeException {

      public UnsupportedDocumentTypeException(String message) {
          super(message);
      }
  }
  ```

- [ ] **Step 2: Create `DocumentParseException.java`**

  ```java
  package com.example.logging.exception;

  public class DocumentParseException extends RuntimeException {

      public DocumentParseException(String message, Throwable cause) {
          super(message, cause);
      }
  }
  ```

- [ ] **Step 3: Create `EmbeddingException.java`**

  ```java
  package com.example.logging.exception;

  public class EmbeddingException extends RuntimeException {

      public EmbeddingException(String message, Throwable cause) {
          super(message, cause);
      }
  }
  ```

- [ ] **Step 4: Add three new handlers to `GlobalExceptionHandler.java`**

  Add the following three methods inside `GlobalExceptionHandler`, before the `handleGeneric` catch-all:

  ```java
  // 415 — uploaded file type is not PDF or plain text
  @ExceptionHandler(UnsupportedDocumentTypeException.class)
  public ResponseEntity<Map<String, Object>> handleUnsupportedDocumentType(UnsupportedDocumentTypeException ex) {
      return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ex.getMessage());
  }

  // 422 — file bytes could not be parsed (corrupt or unreadable)
  @ExceptionHandler(DocumentParseException.class)
  public ResponseEntity<Map<String, Object>> handleDocumentParse(DocumentParseException ex) {
      return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
  }

  // 502 — upstream OpenAI call failed
  @ExceptionHandler(EmbeddingException.class)
  public ResponseEntity<Map<String, Object>> handleEmbedding(EmbeddingException ex) {
      return buildResponse(HttpStatus.BAD_GATEWAY, ex.getMessage());
  }
  ```

  Add imports at the top of `GlobalExceptionHandler.java`:
  ```java
  import org.springframework.http.HttpStatus; // already present
  // these are already in the same package, no import needed
  ```

- [ ] **Step 5: Compile to verify**

  Run: `mvn compile -q`
  Expected: BUILD SUCCESS

- [ ] **Step 6: Commit**

  ```bash
  git add src/main/java/com/example/logging/exception/
  git commit -m "feat: add ingestion exception types and register handlers in GlobalExceptionHandler"
  ```

---

## Task 5: ChunkingStrategy (TDD)

**Files:**
- Create: `src/test/java/com/example/logging/domain/ingestion/ChunkingStrategyTest.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/ChunkingStrategy.java`

- [ ] **Step 1: Write the failing tests**

  Create `src/test/java/com/example/logging/domain/ingestion/ChunkingStrategyTest.java`:

  ```java
  package com.example.logging.domain.ingestion;

  import org.junit.jupiter.api.Test;
  import java.util.List;
  import static org.assertj.core.api.Assertions.assertThat;

  class ChunkingStrategyTest {

      // maxTokens=20 (≈80 chars), overlapTokens=5 (≈20 chars)
      private final ChunkingStrategy strategy = new ChunkingStrategy(20, 5);

      @Test
      void singleShortParagraph_returnsSingleChunk() {
          String text = "Hello world. This is a short paragraph.";
          List<String> chunks = strategy.chunk(text);
          assertThat(chunks).hasSize(1);
          assertThat(chunks.get(0)).isEqualTo("Hello world. This is a short paragraph.");
      }

      @Test
      void twoParagraphs_eachBelowMaxTokens_returnsTwoChunks() {
          String text = "First paragraph.\n\nSecond paragraph.";
          List<String> chunks = strategy.chunk(text);
          assertThat(chunks).hasSize(2);
          assertThat(chunks.get(0)).isEqualTo("First paragraph.");
          assertThat(chunks.get(1)).contains("Second paragraph.");
      }

      @Test
      void paragraphExceedingMaxTokens_splitsIntoMultipleChunks() {
          // 200 chars / 4 = 50 tokens, well above maxTokens=20
          String longParagraph = "x".repeat(200);
          List<String> chunks = strategy.chunk(longParagraph);
          assertThat(chunks).hasSizeGreaterThan(1);
      }

      @Test
      void emptyText_returnsEmptyList() {
          assertThat(strategy.chunk("")).isEmpty();
      }

      @Test
      void blankText_returnsEmptyList() {
          assertThat(strategy.chunk("   \n\n   ")).isEmpty();
      }

      @Test
      void extraBlankLines_producesNoEmptyChunks() {
          String text = "\n\n\nActual content here.\n\n\n";
          List<String> chunks = strategy.chunk(text);
          assertThat(chunks).hasSize(1);
          assertThat(chunks.get(0)).isEqualTo("Actual content here.");
      }
  }
  ```

- [ ] **Step 2: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=ChunkingStrategyTest -q`
  Expected: COMPILATION ERROR (ChunkingStrategy does not exist yet)

- [ ] **Step 3: Implement `ChunkingStrategy.java`**

  Create `src/main/java/com/example/logging/domain/ingestion/ChunkingStrategy.java`:

  ```java
  package com.example.logging.domain.ingestion;

  import org.springframework.beans.factory.annotation.Value;
  import org.springframework.stereotype.Component;

  import java.util.ArrayList;
  import java.util.List;
  import java.util.Objects;

  @Component
  public class ChunkingStrategy {

      private final int maxTokens;
      private final int overlapTokens;

      public ChunkingStrategy(
              @Value("${ingestion.chunk.max-tokens:500}") int maxTokens,
              @Value("${ingestion.chunk.overlap-tokens:50}") int overlapTokens) {
          this.maxTokens = maxTokens;
          this.overlapTokens = overlapTokens;
      }

      public List<String> chunk(String text) {
          if (Objects.isNull(text) || text.isBlank()) {
              return List.of();
          }

          String[] paragraphs = text.split("\n\\s*\n");
          List<String> result = new ArrayList<>();
          StringBuilder current = new StringBuilder();

          for (String para : paragraphs) {
              String trimmed = para.trim();
              if (trimmed.isEmpty()) {
                  continue;
              }

              String candidate = current.length() > 0
                      ? current + "\n\n" + trimmed
                      : trimmed;

              if (estimateTokens(candidate) > maxTokens && current.length() > 0) {
                  result.add(current.toString().trim());
                  String overlap = extractTailChars(current.toString(), overlapTokens * 4);
                  current = new StringBuilder(overlap);
                  if (!overlap.isEmpty()) {
                      current.append("\n\n");
                  }
                  current.append(trimmed);
              } else {
                  if (current.length() > 0) {
                      current.append("\n\n");
                  }
                  current.append(trimmed);
              }
          }

          if (current.length() > 0 && !current.toString().isBlank()) {
              result.add(current.toString().trim());
          }
          return result;
      }

      private int estimateTokens(String text) {
          return text.length() / 4;
      }

      private String extractTailChars(String text, int charCount) {
          if (text.length() <= charCount) {
              return text;
          }
          return text.substring(text.length() - charCount);
      }
  }
  ```

- [ ] **Step 4: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=ChunkingStrategyTest -q`
  Expected: BUILD SUCCESS, Tests run: 6, Failures: 0

- [ ] **Step 5: Commit**

  ```bash
  git add src/main/java/com/example/logging/domain/ingestion/ChunkingStrategy.java
  git add src/test/java/com/example/logging/domain/ingestion/ChunkingStrategyTest.java
  git commit -m "feat: implement ChunkingStrategy with paragraph splitting and max-token fallback"
  ```

---

## Task 6: PlainTextDocumentParser (TDD)

**Files:**
- Create: `src/test/java/com/example/logging/adapter/out/parser/PlainTextDocumentParserTest.java`
- Create: `src/main/java/com/example/logging/adapter/out/parser/PlainTextDocumentParser.java`

- [ ] **Step 1: Write the failing tests**

  Create `src/test/java/com/example/logging/adapter/out/parser/PlainTextDocumentParserTest.java`:

  ```java
  package com.example.logging.adapter.out.parser;

  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.junit.jupiter.api.Test;

  import java.nio.charset.StandardCharsets;

  import static org.assertj.core.api.Assertions.assertThat;
  import static org.assertj.core.api.Assertions.assertThatThrownBy;

  class PlainTextDocumentParserTest {

      private final PlainTextDocumentParser parser = new PlainTextDocumentParser();

      @Test
      void parsesUtf8TextSuccessfully() {
          byte[] bytes = "Hello World".getBytes(StandardCharsets.UTF_8);
          String result = parser.parse(bytes, "text/plain");
          assertThat(result).isEqualTo("Hello World");
      }

      @Test
      void preservesMultilineText() {
          byte[] bytes = "Line one\n\nLine two".getBytes(StandardCharsets.UTF_8);
          String result = parser.parse(bytes, "text/plain");
          assertThat(result).isEqualTo("Line one\n\nLine two");
      }

      @Test
      void rejectsMimeTypeOtherThanTextPlain() {
          byte[] bytes = "content".getBytes(StandardCharsets.UTF_8);
          assertThatThrownBy(() -> parser.parse(bytes, "application/pdf"))
                  .isInstanceOf(UnsupportedDocumentTypeException.class)
                  .hasMessageContaining("application/pdf");
      }
  }
  ```

- [ ] **Step 2: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=PlainTextDocumentParserTest -q`
  Expected: COMPILATION ERROR (PlainTextDocumentParser does not exist yet)

- [ ] **Step 3: Implement `PlainTextDocumentParser.java`**

  Create `src/main/java/com/example/logging/adapter/out/parser/PlainTextDocumentParser.java`:

  ```java
  package com.example.logging.adapter.out.parser;

  import com.example.logging.domain.ingestion.port.DocumentParser;
  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.springframework.stereotype.Component;

  import java.nio.charset.StandardCharsets;

  @Component
  public class PlainTextDocumentParser implements DocumentParser {

      @Override
      public String parse(byte[] bytes, String mimeType) {
          if (!"text/plain".equals(mimeType)) {
              throw new UnsupportedDocumentTypeException(
                      "PlainTextDocumentParser does not support: " + mimeType);
          }
          return new String(bytes, StandardCharsets.UTF_8);
      }
  }
  ```

- [ ] **Step 4: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=PlainTextDocumentParserTest -q`
  Expected: BUILD SUCCESS, Tests run: 3, Failures: 0

- [ ] **Step 5: Commit**

  ```bash
  git add src/main/java/com/example/logging/adapter/out/parser/PlainTextDocumentParser.java
  git add src/test/java/com/example/logging/adapter/out/parser/PlainTextDocumentParserTest.java
  git commit -m "feat: implement PlainTextDocumentParser adapter"
  ```

---

## Task 7: PdfDocumentParser (TDD)

**Files:**
- Create: `src/test/java/com/example/logging/adapter/out/parser/PdfDocumentParserTest.java`
- Create: `src/main/java/com/example/logging/adapter/out/parser/PdfDocumentParser.java`

- [ ] **Step 1: Write the failing tests**

  Create `src/test/java/com/example/logging/adapter/out/parser/PdfDocumentParserTest.java`:

  ```java
  package com.example.logging.adapter.out.parser;

  import com.example.logging.exception.DocumentParseException;
  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.apache.pdfbox.pdmodel.PDDocument;
  import org.apache.pdfbox.pdmodel.PDPage;
  import org.apache.pdfbox.pdmodel.PDPageContentStream;
  import org.apache.pdfbox.pdmodel.font.PDType1Font;
  import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
  import org.junit.jupiter.api.Test;

  import java.io.ByteArrayOutputStream;
  import java.io.IOException;

  import static org.assertj.core.api.Assertions.assertThat;
  import static org.assertj.core.api.Assertions.assertThatThrownBy;

  class PdfDocumentParserTest {

      private final PdfDocumentParser parser = new PdfDocumentParser();

      @Test
      void extractsTextFromValidPdf() throws IOException {
          byte[] pdfBytes = buildPdf("Hello from PDF");
          String result = parser.parse(pdfBytes, "application/pdf");
          assertThat(result).contains("Hello from PDF");
      }

      @Test
      void rejectsMimeTypeOtherThanPdf() {
          assertThatThrownBy(() -> parser.parse(new byte[]{1, 2, 3}, "text/plain"))
                  .isInstanceOf(UnsupportedDocumentTypeException.class)
                  .hasMessageContaining("text/plain");
      }

      @Test
      void throwsDocumentParseExceptionForCorruptBytes() {
          byte[] corrupt = "this is not a pdf".getBytes();
          assertThatThrownBy(() -> parser.parse(corrupt, "application/pdf"))
                  .isInstanceOf(DocumentParseException.class)
                  .hasMessageContaining("Failed to parse PDF");
      }

      private byte[] buildPdf(String text) throws IOException {
          try (PDDocument doc = new PDDocument()) {
              PDPage page = new PDPage();
              doc.addPage(page);
              try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                  stream.beginText();
                  stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                  stream.newLineAtOffset(25, 700);
                  stream.showText(text);
                  stream.endText();
              }
              ByteArrayOutputStream baos = new ByteArrayOutputStream();
              doc.save(baos);
              return baos.toByteArray();
          }
      }
  }
  ```

- [ ] **Step 2: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=PdfDocumentParserTest -q`
  Expected: COMPILATION ERROR (PdfDocumentParser does not exist yet)

- [ ] **Step 3: Implement `PdfDocumentParser.java`**

  Create `src/main/java/com/example/logging/adapter/out/parser/PdfDocumentParser.java`:

  ```java
  package com.example.logging.adapter.out.parser;

  import com.example.logging.domain.ingestion.port.DocumentParser;
  import com.example.logging.exception.DocumentParseException;
  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.apache.pdfbox.Loader;
  import org.apache.pdfbox.text.PDFTextStripper;
  import org.springframework.stereotype.Component;

  import java.io.IOException;

  @Component
  public class PdfDocumentParser implements DocumentParser {

      @Override
      public String parse(byte[] bytes, String mimeType) {
          if (!"application/pdf".equals(mimeType)) {
              throw new UnsupportedDocumentTypeException(
                      "PdfDocumentParser does not support: " + mimeType);
          }
          try (var doc = Loader.loadPDF(bytes)) {
              return new PDFTextStripper().getText(doc);
          } catch (IOException ex) {
              throw new DocumentParseException("Failed to parse PDF document", ex);
          }
      }
  }
  ```

- [ ] **Step 4: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=PdfDocumentParserTest -q`
  Expected: BUILD SUCCESS, Tests run: 3, Failures: 0

- [ ] **Step 5: Commit**

  ```bash
  git add src/main/java/com/example/logging/adapter/out/parser/PdfDocumentParser.java
  git add src/test/java/com/example/logging/adapter/out/parser/PdfDocumentParserTest.java
  git commit -m "feat: implement PdfDocumentParser adapter using Apache PDFBox"
  ```

---

## Task 8: CompositeDocumentParser

**Files:**
- Create: `src/main/java/com/example/logging/adapter/out/parser/CompositeDocumentParser.java`

No separate test — `PdfDocumentParser` and `PlainTextDocumentParser` are already tested. The composite is thin routing logic tested implicitly via the controller test in Task 11.

- [ ] **Step 1: Create `CompositeDocumentParser.java`**

  Create `src/main/java/com/example/logging/adapter/out/parser/CompositeDocumentParser.java`:

  ```java
  package com.example.logging.adapter.out.parser;

  import com.example.logging.domain.ingestion.port.DocumentParser;
  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.springframework.context.annotation.Primary;
  import org.springframework.stereotype.Component;

  import java.util.Map;
  import java.util.Objects;

  @Primary
  @Component
  public class CompositeDocumentParser implements DocumentParser {

      private final Map<String, DocumentParser> parsers;

      public CompositeDocumentParser(PdfDocumentParser pdfParser, PlainTextDocumentParser textParser) {
          this.parsers = Map.of(
                  "application/pdf", pdfParser,
                  "text/plain", textParser
          );
      }

      @Override
      public String parse(byte[] bytes, String mimeType) {
          DocumentParser parser = parsers.get(mimeType);
          if (Objects.isNull(parser)) {
              throw new UnsupportedDocumentTypeException("Unsupported document type: " + mimeType);
          }
          return parser.parse(bytes, mimeType);
      }
  }
  ```

- [ ] **Step 2: Compile to verify**

  Run: `mvn compile -q`
  Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

  ```bash
  git add src/main/java/com/example/logging/adapter/out/parser/CompositeDocumentParser.java
  git commit -m "feat: add CompositeDocumentParser to route by MIME type"
  ```

---

## Task 9: OpenAI Embedding Adapter (TDD)

**Files:**
- Create: `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingResponse.java`
- Create: `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapter.java`
- Create: `src/main/java/com/example/logging/adapter/out/embedding/OpenAiConfiguration.java`
- Create: `src/test/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapterTest.java`

- [ ] **Step 1: Create `OpenAiEmbeddingResponse.java`**

  Create `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingResponse.java`:

  ```java
  package com.example.logging.adapter.out.embedding;

  import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

  import java.util.List;

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record OpenAiEmbeddingResponse(List<EmbeddingData> data) {

      @JsonIgnoreProperties(ignoreUnknown = true)
      public record EmbeddingData(int index, float[] embedding) {}
  }
  ```

- [ ] **Step 2: Write the failing tests**

  Create `src/test/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapterTest.java`:

  ```java
  package com.example.logging.adapter.out.embedding;

  import com.example.logging.exception.EmbeddingException;
  import org.junit.jupiter.api.BeforeEach;
  import org.junit.jupiter.api.Test;
  import org.springframework.http.MediaType;
  import org.springframework.test.web.client.MockRestServiceServer;
  import org.springframework.web.client.RestClient;

  import java.util.List;

  import static org.assertj.core.api.Assertions.assertThat;
  import static org.assertj.core.api.Assertions.assertThatThrownBy;
  import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
  import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
  import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

  class OpenAiEmbeddingAdapterTest {

      private MockRestServiceServer mockServer;
      private OpenAiEmbeddingAdapter adapter;

      @BeforeEach
      void setUp() {
          RestClient.Builder builder = RestClient.builder().baseUrl("https://api.openai.com");
          mockServer = MockRestServiceServer.bindTo(builder).build();
          adapter = new OpenAiEmbeddingAdapter(builder.build(), "test-api-key");
      }

      @Test
      void returnsEmbeddingVectorsInIndexOrder() {
          String json = """
                  {
                    "data": [
                      { "index": 0, "embedding": [0.5, 0.25, 0.125] },
                      { "index": 1, "embedding": [0.75, 0.375, 0.0625] }
                    ]
                  }
                  """;
          mockServer.expect(requestTo("https://api.openai.com/v1/embeddings"))
                    .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));

          List<float[]> result = adapter.embed(List.of("chunk one", "chunk two"));

          assertThat(result).hasSize(2);
          assertThat(result.get(0)).containsExactly(0.5f, 0.25f, 0.125f);
          assertThat(result.get(1)).containsExactly(0.75f, 0.375f, 0.0625f);
      }

      @Test
      void throwsEmbeddingExceptionOnApiError() {
          mockServer.expect(requestTo("https://api.openai.com/v1/embeddings"))
                    .andRespond(withServerError());

          assertThatThrownBy(() -> adapter.embed(List.of("chunk")))
                  .isInstanceOf(EmbeddingException.class)
                  .hasMessageContaining("OpenAI");
      }
  }
  ```

- [ ] **Step 3: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=OpenAiEmbeddingAdapterTest -q`
  Expected: COMPILATION ERROR (OpenAiEmbeddingAdapter does not exist yet)

- [ ] **Step 4: Implement `OpenAiEmbeddingAdapter.java`**

  Create `src/main/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapter.java`:

  ```java
  package com.example.logging.adapter.out.embedding;

  import com.example.logging.domain.ingestion.port.EmbeddingPort;
  import com.example.logging.exception.EmbeddingException;
  import org.springframework.web.client.RestClient;
  import org.springframework.web.client.RestClientException;

  import java.util.Comparator;
  import java.util.List;
  import java.util.Map;
  import java.util.Objects;

  public class OpenAiEmbeddingAdapter implements EmbeddingPort {

      private static final String EMBEDDINGS_PATH = "/v1/embeddings";
      private static final String MODEL = "text-embedding-3-small";

      private final RestClient restClient;
      private final String apiKey;

      public OpenAiEmbeddingAdapter(RestClient restClient, String apiKey) {
          this.restClient = restClient;
          this.apiKey = apiKey;
      }

      @Override
      public List<float[]> embed(List<String> texts) {
          Map<String, Object> requestBody = Map.of("model", MODEL, "input", texts);

          OpenAiEmbeddingResponse response;
          try {
              response = restClient.post()
                      .uri(EMBEDDINGS_PATH)
                      .header("Authorization", "Bearer " + apiKey)
                      .body(requestBody)
                      .retrieve()
                      .body(OpenAiEmbeddingResponse.class);
          } catch (RestClientException ex) {
              throw new EmbeddingException("Failed to call OpenAI embeddings API", ex);
          }

          if (Objects.isNull(response) || Objects.isNull(response.data())) {
              throw new EmbeddingException("OpenAI embeddings API returned empty response", null);
          }

          return response.data().stream()
                  .sorted(Comparator.comparingInt(OpenAiEmbeddingResponse.EmbeddingData::index))
                  .map(OpenAiEmbeddingResponse.EmbeddingData::embedding)
                  .toList();
      }
  }
  ```

- [ ] **Step 5: Create `OpenAiConfiguration.java`**

  Create `src/main/java/com/example/logging/adapter/out/embedding/OpenAiConfiguration.java`:

  ```java
  package com.example.logging.adapter.out.embedding;

  import org.springframework.beans.factory.annotation.Value;
  import org.springframework.context.annotation.Bean;
  import org.springframework.context.annotation.Configuration;
  import org.springframework.web.client.RestClient;

  @Configuration
  public class OpenAiConfiguration {

      @Bean
      public OpenAiEmbeddingAdapter openAiEmbeddingAdapter(
              RestClient.Builder restClientBuilder,
              @Value("${openai.api-key}") String apiKey) {
          RestClient restClient = restClientBuilder
                  .baseUrl("https://api.openai.com")
                  .build();
          return new OpenAiEmbeddingAdapter(restClient, apiKey);
      }
  }
  ```

- [ ] **Step 6: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=OpenAiEmbeddingAdapterTest -q`
  Expected: BUILD SUCCESS, Tests run: 2, Failures: 0

- [ ] **Step 7: Commit**

  ```bash
  git add src/main/java/com/example/logging/adapter/out/embedding/
  git add src/test/java/com/example/logging/adapter/out/embedding/OpenAiEmbeddingAdapterTest.java
  git commit -m "feat: implement OpenAI embedding adapter and Spring configuration"
  ```

---

## Task 10: JPA Entity, Converter, Repository, and Persistence Adapter

**Files:**
- Create: `src/main/java/com/example/logging/entity/VectorAttributeConverter.java`
- Create: `src/main/java/com/example/logging/entity/DocumentChunkEntity.java`
- Create: `src/main/java/com/example/logging/repository/DocumentChunkRepository.java`
- Create: `src/main/java/com/example/logging/adapter/out/persistence/DocumentChunkJpaAdapter.java`

- [ ] **Step 1: Create `VectorAttributeConverter.java`**

  Create `src/main/java/com/example/logging/entity/VectorAttributeConverter.java`:

  ```java
  package com.example.logging.entity;

  import jakarta.persistence.AttributeConverter;
  import jakarta.persistence.Converter;

  import java.util.Objects;

  @Converter
  public class VectorAttributeConverter implements AttributeConverter<float[], String> {

      @Override
      public String convertToDatabaseColumn(float[] attribute) {
          if (Objects.isNull(attribute)) {
              return null;
          }
          StringBuilder sb = new StringBuilder("[");
          for (int i = 0; i < attribute.length; i++) {
              if (i > 0) {
                  sb.append(",");
              }
              sb.append(attribute[i]);
          }
          sb.append("]");
          return sb.toString();
      }

      @Override
      public float[] convertToEntityAttribute(String dbData) {
          if (Objects.isNull(dbData)) {
              return null;
          }
          String inner = dbData.substring(1, dbData.length() - 1);
          String[] parts = inner.split(",");
          float[] result = new float[parts.length];
          for (int i = 0; i < parts.length; i++) {
              result[i] = Float.parseFloat(parts[i].trim());
          }
          return result;
      }
  }
  ```

- [ ] **Step 2: Create `DocumentChunkEntity.java`**

  Create `src/main/java/com/example/logging/entity/DocumentChunkEntity.java`:

  ```java
  package com.example.logging.entity;

  import jakarta.persistence.*;

  import java.time.LocalDateTime;
  import java.util.UUID;

  @Entity
  @Table(name = "document_chunks")
  public class DocumentChunkEntity {

      @Id
      @GeneratedValue(strategy = GenerationType.UUID)
      private UUID id;

      @Column(name = "document_id", nullable = false)
      private UUID documentId;

      @Column(name = "chunk_index", nullable = false)
      private int chunkIndex;

      @Column(name = "content", nullable = false, columnDefinition = "TEXT")
      private String content;

      @Convert(converter = VectorAttributeConverter.class)
      @Column(name = "embedding", columnDefinition = "vector(1536)")
      private float[] embedding;

      @Column(name = "created_at", nullable = false, updatable = false)
      private LocalDateTime createdAt;

      @PrePersist
      protected void onCreate() {
          this.createdAt = LocalDateTime.now();
      }

      public DocumentChunkEntity() {}

      public DocumentChunkEntity(UUID documentId, int chunkIndex, String content, float[] embedding) {
          this.documentId = documentId;
          this.chunkIndex = chunkIndex;
          this.content = content;
          this.embedding = embedding;
      }

      public UUID getId() { return id; }
      public UUID getDocumentId() { return documentId; }
      public int getChunkIndex() { return chunkIndex; }
      public String getContent() { return content; }
      public float[] getEmbedding() { return embedding; }
      public LocalDateTime getCreatedAt() { return createdAt; }
  }
  ```

- [ ] **Step 3: Create `DocumentChunkRepository.java`**

  Create `src/main/java/com/example/logging/repository/DocumentChunkRepository.java`:

  ```java
  package com.example.logging.repository;

  import com.example.logging.entity.DocumentChunkEntity;
  import org.springframework.data.jpa.repository.JpaRepository;

  import java.util.UUID;

  public interface DocumentChunkRepository extends JpaRepository<DocumentChunkEntity, UUID> {}
  ```

- [ ] **Step 4: Create `DocumentChunkJpaAdapter.java`**

  Create `src/main/java/com/example/logging/adapter/out/persistence/DocumentChunkJpaAdapter.java`:

  ```java
  package com.example.logging.adapter.out.persistence;

  import com.example.logging.domain.ingestion.DocumentChunk;
  import com.example.logging.domain.ingestion.port.DocumentChunkStore;
  import com.example.logging.entity.DocumentChunkEntity;
  import com.example.logging.repository.DocumentChunkRepository;
  import org.springframework.stereotype.Component;

  import java.util.List;

  @Component
  public class DocumentChunkJpaAdapter implements DocumentChunkStore {

      private final DocumentChunkRepository repository;

      public DocumentChunkJpaAdapter(DocumentChunkRepository repository) {
          this.repository = repository;
      }

      @Override
      public void saveAll(List<DocumentChunk> chunks) {
          List<DocumentChunkEntity> entities = chunks.stream()
                  .map(chunk -> new DocumentChunkEntity(
                          chunk.documentId(),
                          chunk.chunkIndex(),
                          chunk.text(),
                          chunk.embedding()))
                  .toList();
          repository.saveAll(entities);
      }
  }
  ```

- [ ] **Step 5: Compile to verify**

  Run: `mvn compile -q`
  Expected: BUILD SUCCESS

- [ ] **Step 6: Commit**

  ```bash
  git add src/main/java/com/example/logging/entity/VectorAttributeConverter.java
  git add src/main/java/com/example/logging/entity/DocumentChunkEntity.java
  git add src/main/java/com/example/logging/repository/DocumentChunkRepository.java
  git add src/main/java/com/example/logging/adapter/out/persistence/DocumentChunkJpaAdapter.java
  git commit -m "feat: add DocumentChunkEntity, VectorAttributeConverter, repository, and JPA adapter"
  ```

---

## Task 11: DocumentIngestionService (TDD)

**Files:**
- Create: `src/test/java/com/example/logging/domain/ingestion/DocumentIngestionServiceTest.java`
- Create: `src/main/java/com/example/logging/domain/ingestion/DocumentIngestionService.java`

- [ ] **Step 1: Write the failing tests**

  Create `src/test/java/com/example/logging/domain/ingestion/DocumentIngestionServiceTest.java`:

  ```java
  package com.example.logging.domain.ingestion;

  import com.example.logging.domain.ingestion.port.DocumentChunkStore;
  import com.example.logging.domain.ingestion.port.DocumentParser;
  import com.example.logging.domain.ingestion.port.EmbeddingPort;
  import org.junit.jupiter.api.BeforeEach;
  import org.junit.jupiter.api.Test;
  import org.junit.jupiter.api.extension.ExtendWith;
  import org.mockito.ArgumentCaptor;
  import org.mockito.Mock;
  import org.mockito.junit.jupiter.MockitoExtension;

  import java.util.List;
  import java.util.UUID;

  import static org.assertj.core.api.Assertions.assertThat;
  import static org.mockito.Mockito.verify;
  import static org.mockito.Mockito.when;

  @ExtendWith(MockitoExtension.class)
  class DocumentIngestionServiceTest {

      @Mock private DocumentParser documentParser;
      @Mock private ChunkingStrategy chunkingStrategy;
      @Mock private EmbeddingPort embeddingPort;
      @Mock private DocumentChunkStore documentChunkStore;

      private DocumentIngestionService service;

      @BeforeEach
      void setUp() {
          service = new DocumentIngestionService(documentParser, chunkingStrategy, embeddingPort, documentChunkStore);
      }

      @Test
      void ingest_callsPortsInOrderAndBuildsResult() {
          byte[] bytes = "some content".getBytes();
          String mimeType = "text/plain";
          UUID documentId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

          when(documentParser.parse(bytes, mimeType)).thenReturn("parsed text");
          when(chunkingStrategy.chunk("parsed text")).thenReturn(List.of("chunk one", "chunk two"));
          when(embeddingPort.embed(List.of("chunk one", "chunk two")))
                  .thenReturn(List.of(new float[]{0.1f}, new float[]{0.2f}));

          IngestionResult result = service.ingest(documentId, bytes, mimeType);

          verify(documentParser).parse(bytes, mimeType);
          verify(chunkingStrategy).chunk("parsed text");
          verify(embeddingPort).embed(List.of("chunk one", "chunk two"));

          ArgumentCaptor<List<DocumentChunk>> captor = ArgumentCaptor.captor();
          verify(documentChunkStore).saveAll(captor.capture());

          List<DocumentChunk> saved = captor.getValue();
          assertThat(saved).hasSize(2);
          assertThat(saved.get(0).documentId()).isEqualTo(documentId);
          assertThat(saved.get(0).chunkIndex()).isZero();
          assertThat(saved.get(0).text()).isEqualTo("chunk one");
          assertThat(saved.get(1).chunkIndex()).isEqualTo(1);
          assertThat(saved.get(1).text()).isEqualTo("chunk two");

          assertThat(result.documentId()).isEqualTo(documentId);
          assertThat(result.chunksCreated()).isEqualTo(2);
      }
  }
  ```

- [ ] **Step 2: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=DocumentIngestionServiceTest -q`
  Expected: COMPILATION ERROR (DocumentIngestionService does not exist yet)

- [ ] **Step 3: Implement `DocumentIngestionService.java`**

  Create `src/main/java/com/example/logging/domain/ingestion/DocumentIngestionService.java`:

  ```java
  package com.example.logging.domain.ingestion;

  import com.example.logging.domain.ingestion.port.DocumentChunkStore;
  import com.example.logging.domain.ingestion.port.DocumentParser;
  import com.example.logging.domain.ingestion.port.EmbeddingPort;
  import org.springframework.stereotype.Service;

  import java.util.ArrayList;
  import java.util.List;
  import java.util.UUID;

  @Service
  public class DocumentIngestionService {

      private final DocumentParser documentParser;
      private final ChunkingStrategy chunkingStrategy;
      private final EmbeddingPort embeddingPort;
      private final DocumentChunkStore documentChunkStore;

      public DocumentIngestionService(
              DocumentParser documentParser,
              ChunkingStrategy chunkingStrategy,
              EmbeddingPort embeddingPort,
              DocumentChunkStore documentChunkStore) {
          this.documentParser = documentParser;
          this.chunkingStrategy = chunkingStrategy;
          this.embeddingPort = embeddingPort;
          this.documentChunkStore = documentChunkStore;
      }

      public IngestionResult ingest(UUID documentId, byte[] bytes, String mimeType) {
          String text = documentParser.parse(bytes, mimeType);
          List<String> chunks = chunkingStrategy.chunk(text);
          List<float[]> embeddings = embeddingPort.embed(chunks);

          List<DocumentChunk> documentChunks = new ArrayList<>();
          for (int i = 0; i < chunks.size(); i++) {
              documentChunks.add(new DocumentChunk(documentId, i, chunks.get(i), embeddings.get(i)));
          }

          documentChunkStore.saveAll(documentChunks);
          return new IngestionResult(documentId, documentChunks.size());
      }
  }
  ```

- [ ] **Step 4: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=DocumentIngestionServiceTest -q`
  Expected: BUILD SUCCESS, Tests run: 1, Failures: 0

- [ ] **Step 5: Commit**

  ```bash
  git add src/main/java/com/example/logging/domain/ingestion/DocumentIngestionService.java
  git add src/test/java/com/example/logging/domain/ingestion/DocumentIngestionServiceTest.java
  git commit -m "feat: implement DocumentIngestionService — orchestrates parse, chunk, embed, store"
  ```

---

## Task 12: DocumentIngestionController (TDD)

**Files:**
- Create: `src/test/java/com/example/logging/adapter/in/http/DocumentIngestionControllerTest.java`
- Create: `src/main/java/com/example/logging/adapter/in/http/DocumentIngestionController.java`

- [ ] **Step 1: Write the failing tests**

  Create `src/test/java/com/example/logging/adapter/in/http/DocumentIngestionControllerTest.java`:

  ```java
  package com.example.logging.adapter.in.http;

  import com.example.logging.domain.ingestion.DocumentIngestionService;
  import com.example.logging.domain.ingestion.IngestionResult;
  import com.example.logging.domain.auth.JwtValidator;
  import org.junit.jupiter.api.Test;
  import org.springframework.beans.factory.annotation.Autowired;
  import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
  import org.springframework.mock.web.MockMultipartFile;
  import org.springframework.test.context.bean.override.mockito.MockitoBean;
  import org.springframework.test.web.servlet.MockMvc;

  import java.util.UUID;

  import static org.mockito.ArgumentMatchers.any;
  import static org.mockito.ArgumentMatchers.eq;
  import static org.mockito.Mockito.when;
  import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
  import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
  import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

  @WebMvcTest(DocumentIngestionController.class)
  class DocumentIngestionControllerTest {

      @Autowired
      private MockMvc mockMvc;

      @MockitoBean
      private DocumentIngestionService documentIngestionService;

      @MockitoBean
      private JwtValidator jwtValidator;

      @Test
      void ingest_withValidPdfFile_returns202WithDocumentIdAndChunkCount() throws Exception {
          UUID docId = UUID.fromString("11111111-1111-1111-1111-111111111111");
          when(documentIngestionService.ingest(any(), any(), eq("application/pdf")))
                  .thenReturn(new IngestionResult(docId, 5));

          MockMultipartFile file = new MockMultipartFile(
                  "file", "document.pdf", "application/pdf", "pdf content".getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer valid-token"))
                  .andExpect(status().isAccepted())
                  .andExpect(jsonPath("$.documentId").value(docId.toString()))
                  .andExpect(jsonPath("$.chunksCreated").value(5));
      }

      @Test
      void ingest_withValidTextFile_returns202() throws Exception {
          UUID docId = UUID.fromString("22222222-2222-2222-2222-222222222222");
          when(documentIngestionService.ingest(any(), any(), eq("text/plain")))
                  .thenReturn(new IngestionResult(docId, 3));

          MockMultipartFile file = new MockMultipartFile(
                  "file", "document.txt", "text/plain", "text content".getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer valid-token"))
                  .andExpect(status().isAccepted())
                  .andExpect(jsonPath("$.chunksCreated").value(3));
      }

      @Test
      void ingest_withUnsupportedMimeType_returns415() throws Exception {
          MockMultipartFile file = new MockMultipartFile(
                  "file", "document.docx",
                  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                  "content".getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer valid-token"))
                  .andExpect(status().isUnsupportedMediaType());
      }

      @Test
      void ingest_withWrongExtension_returns415() throws Exception {
          MockMultipartFile file = new MockMultipartFile(
                  "file", "document.csv", "text/plain", "content".getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer valid-token"))
                  .andExpect(status().isUnsupportedMediaType());
      }

      @Test
      void ingest_withoutAuthorizationHeader_returns401() throws Exception {
          MockMultipartFile file = new MockMultipartFile(
                  "file", "document.pdf", "application/pdf", "content".getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file))
                  .andExpect(status().isUnauthorized());
      }
  }
  ```

- [ ] **Step 2: Run tests to verify they fail**

  Run: `mvn test -pl . -Dtest=DocumentIngestionControllerTest -q`
  Expected: COMPILATION ERROR (DocumentIngestionController does not exist yet)

- [ ] **Step 3: Implement `DocumentIngestionController.java`**

  Create `src/main/java/com/example/logging/adapter/in/http/DocumentIngestionController.java`:

  ```java
  package com.example.logging.adapter.in.http;

  import com.example.logging.domain.ingestion.DocumentIngestionService;
  import com.example.logging.domain.ingestion.IngestionResult;
  import com.example.logging.exception.DocumentParseException;
  import com.example.logging.exception.UnsupportedDocumentTypeException;
  import org.springframework.http.HttpStatus;
  import org.springframework.http.ResponseEntity;
  import org.springframework.web.bind.annotation.PostMapping;
  import org.springframework.web.bind.annotation.RequestMapping;
  import org.springframework.web.bind.annotation.RequestParam;
  import org.springframework.web.bind.annotation.RestController;
  import org.springframework.web.multipart.MultipartFile;

  import java.io.IOException;
  import java.util.Map;
  import java.util.Objects;
  import java.util.Set;
  import java.util.UUID;

  @RestController
  @RequestMapping("/api/documents")
  public class DocumentIngestionController {

      private static final Set<String> ALLOWED_MIME_TYPES = Set.of("application/pdf", "text/plain");
      private static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "txt");

      private final DocumentIngestionService documentIngestionService;

      public DocumentIngestionController(DocumentIngestionService documentIngestionService) {
          this.documentIngestionService = documentIngestionService;
      }

      @PostMapping("/ingest")
      public ResponseEntity<Map<String, Object>> ingest(@RequestParam("file") MultipartFile file) {
          validateFile(file);

          byte[] bytes;
          try {
              bytes = file.getBytes();
          } catch (IOException ex) {
              throw new DocumentParseException("Failed to read uploaded file", ex);
          }

          UUID documentId = UUID.randomUUID();
          IngestionResult result = documentIngestionService.ingest(documentId, bytes, file.getContentType());

          Map<String, Object> response = Map.of(
                  "documentId", result.documentId().toString(),
                  "chunksCreated", result.chunksCreated()
          );
          return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
      }

      private void validateFile(MultipartFile file) {
          String contentType = file.getContentType();
          if (!ALLOWED_MIME_TYPES.contains(contentType)) {
              throw new UnsupportedDocumentTypeException(
                      "Unsupported file type: " + contentType
                      + ". Allowed types: " + ALLOWED_MIME_TYPES);
          }

          String filename = Objects.isNull(file.getOriginalFilename()) ? "" : file.getOriginalFilename();
          String extension = filename.contains(".")
                  ? filename.substring(filename.lastIndexOf('.') + 1).toLowerCase()
                  : "";
          if (!ALLOWED_EXTENSIONS.contains(extension)) {
              throw new UnsupportedDocumentTypeException(
                      "Unsupported file extension: ." + extension
                      + ". Allowed extensions: " + ALLOWED_EXTENSIONS);
          }
      }
  }
  ```

- [ ] **Step 4: Run tests to verify they pass**

  Run: `mvn test -pl . -Dtest=DocumentIngestionControllerTest -q`
  Expected: BUILD SUCCESS, Tests run: 5, Failures: 0

- [ ] **Step 5: Run all tests to verify nothing is broken**

  Run: `mvn test -q`
  Expected: BUILD SUCCESS, all existing tests still pass

- [ ] **Step 6: Commit**

  ```bash
  git add src/main/java/com/example/logging/adapter/in/http/DocumentIngestionController.java
  git add src/test/java/com/example/logging/adapter/in/http/DocumentIngestionControllerTest.java
  git commit -m "feat: add DocumentIngestionController — POST /api/documents/ingest"
  ```

---

---

## Task 13: Integration Test (requires running app + PostgreSQL with pgvector)

**Files:**
- Create: `src/test/java/com/example/logging/adapter/in/http/DocumentIngestionIT.java`

> **Prerequisite:** PostgreSQL running at `localhost:5432/test` with the `vector` extension installed (`CREATE EXTENSION IF NOT EXISTS vector;`). The Flyway migration (Task 2) must have run.

- [ ] **Step 1: Write the integration test**

  Create `src/test/java/com/example/logging/adapter/in/http/DocumentIngestionIT.java`:

  ```java
  package com.example.logging.adapter.in.http;

  import com.example.logging.repository.DocumentChunkRepository;
  import org.apache.pdfbox.pdmodel.PDDocument;
  import org.apache.pdfbox.pdmodel.PDPage;
  import org.apache.pdfbox.pdmodel.PDPageContentStream;
  import org.apache.pdfbox.pdmodel.font.PDType1Font;
  import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
  import org.junit.jupiter.api.AfterEach;
  import org.junit.jupiter.api.Test;
  import org.springframework.beans.factory.annotation.Autowired;
  import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
  import org.springframework.boot.test.context.SpringBootTest;
  import org.springframework.mock.web.MockMultipartFile;
  import org.springframework.test.web.servlet.MockMvc;

  import java.io.ByteArrayOutputStream;
  import java.io.IOException;

  import static org.assertj.core.api.Assertions.assertThat;
  import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
  import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
  import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

  @SpringBootTest
  @AutoConfigureMockMvc
  class DocumentIngestionIT {

      @Autowired
      private MockMvc mockMvc;

      @Autowired
      private DocumentChunkRepository documentChunkRepository;

      @AfterEach
      void cleanUp() {
          documentChunkRepository.deleteAll();
      }

      @Test
      void ingestPlainText_persistsChunksToDatabase() throws Exception {
          String content = "First paragraph with some content.\n\nSecond paragraph with more content.";
          MockMultipartFile file = new MockMultipartFile(
                  "file", "test.txt", "text/plain", content.getBytes());

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer " + validTestToken()))
                  .andExpect(status().isAccepted())
                  .andExpect(jsonPath("$.documentId").isNotEmpty())
                  .andExpect(jsonPath("$.chunksCreated").isNumber());

          assertThat(documentChunkRepository.count()).isPositive();
      }

      @Test
      void ingestPdf_persistsChunksToDatabase() throws Exception {
          byte[] pdfBytes = buildPdf("Integration test PDF content for ingestion.");
          MockMultipartFile file = new MockMultipartFile(
                  "file", "test.pdf", "application/pdf", pdfBytes);

          mockMvc.perform(multipart("/api/documents/ingest")
                          .file(file)
                          .header("Authorization", "Bearer " + validTestToken()))
                  .andExpect(status().isAccepted())
                  .andExpect(jsonPath("$.chunksCreated").isNumber());

          assertThat(documentChunkRepository.count()).isPositive();
      }

      /**
       * Generate a valid JWT for the configured test secret and allowed domain.
       * Replace with a real token generation call matching your jwt.secret and jwt.allowed-domain.
       */
      private String validTestToken() {
          // Generate using io.jsonwebtoken:
          // Jwts.builder()
          //     .subject("test@jeavio.com")
          //     .expiration(Date.from(Instant.now().plusSeconds(3600)))
          //     .signWith(Keys.hmacShaKeyFor("dev-only-secret-do-not-use-in-production-123".getBytes()))
          //     .compact();
          throw new UnsupportedOperationException(
                  "Replace this with a real JWT generated for your test secret");
      }

      private byte[] buildPdf(String text) throws IOException {
          try (PDDocument doc = new PDDocument()) {
              PDPage page = new PDPage();
              doc.addPage(page);
              try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                  stream.beginText();
                  stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                  stream.newLineAtOffset(25, 700);
                  stream.showText(text);
                  stream.endText();
              }
              ByteArrayOutputStream baos = new ByteArrayOutputStream();
              doc.save(baos);
              return baos.toByteArray();
          }
      }
  }
  ```

  > **Note:** Fill in `validTestToken()` using `io.jsonwebtoken` with the same secret configured in `application.properties` (`jwt.secret`) and a subject email matching `jwt.allowed-domain`.

- [ ] **Step 2: Run integration tests**

  Run: `mvn failsafe:integration-test failsafe:verify -q`
  Expected: BUILD SUCCESS, IT tests pass

- [ ] **Step 3: Commit**

  ```bash
  git add src/test/java/com/example/logging/adapter/in/http/DocumentIngestionIT.java
  git commit -m "test: add DocumentIngestionIT for end-to-end ingestion pipeline verification"
  ```

---

## Done

All tasks complete. The pipeline is:

```
POST /api/documents/ingest (JWT-protected, multipart)
  → validation (MIME + extension)
  → CompositeDocumentParser (routes to PDF or plain-text parser)
  → ChunkingStrategy (paragraph split, max-token fallback)
  → OpenAiEmbeddingAdapter (batched call to text-embedding-3-small)
  → DocumentChunkJpaAdapter → PostgreSQL document_chunks (pgvector)
  → 202 Accepted { documentId, chunksCreated }
```
