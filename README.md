# AI-Powered RAG Microservices Platform

**Live demo:** https://ai-rag-microservices-java.onrender.com

A Spring Boot RAG (Retrieval-Augmented Generation) service that ingests documents, embeds them
locally with an ONNX sentence-transformer, routes each question between retrieval-grounded
answering and a direct LLM call, and publishes analytics events to Kafka.

- **Java 21** / Spring Boot 4.1
- **Spring AI** with an OpenAI-compatible chat provider (Groq by default)
- **Local ONNX embeddings** - all-MiniLM-L6-v2 runs in-process (no embedding API key)
- **Apache Kafka** event pipeline for ingestion and query analytics
- **MySQL** in Docker, **H2** for zero-config local runs and the free Render deployment
- **Spring Security + JWT** auth, per-user conversation history
- **Resilience4j** circuit breaker + retry with a graceful fallback
- Single-page dashboard served from `src/main/resources/static`

## Architecture

```
                       +---------------------------+
   Browser / curl ---> |  Spring Boot REST API     |
                       |  /api/auth  /api/query    |
                       |  /api/ingest /api/events  |
                       +------------+--------------+
                                    |
              +---------------------+----------------------+
              |                     |                      |
      +-------v------+     +--------v--------+     +-------v--------+
      | JWT security |     | RAG pipeline    |     | Analytics events|
      | users (JPA)  |     | intent router   |     | EventPublisher  |
      +-------+------+     | retrieval       |     +---+--------+----+
              |            | LLM (resilient) |         |        |
      +-------v------+     +---+---------+---+         |        |
      | MySQL / H2   |         |         |             |        |
      +--------------+  +------v--+  +---v--------+  Kafka   in-process
                        | ONNX    |  | SimpleVector|         event log
                        | MiniLM  |  | Store (H2 / |
                        | embed   |  | snapshot)   |
                        +---------+  +-------------+
```

### RAG vs direct LLM routing

`IntentClassificationService` embeds the question and searches the vector store first:

1. If the best chunk clears `RAG_SIMILARITY_FLOOR` (default `0.35`), the question is answered with
   numbered context chunks (`RAG_QUERY`) and the response cites each source.
2. Otherwise the question goes straight to the chat model (`DIRECT_LLM`) without polluting the
   prompt with weak matches.

The chat call is wrapped in `@CircuitBreaker` + `@Retry` (instance `llmRouter`). When the provider
is down, out of quota, or no API key is configured, the fallback returns the retrieved excerpts
(for RAG) or a friendly notice, and records an `llm.fallback` event.

## Quick start (local, zero config)

Requirements: JDK 21+ (the Maven build targets Java 21).

```powershell
.\mvnw.cmd spring-boot:run
```

Then open http://localhost:8080.

Defaults: H2 in-memory database, in-process event transport, demo knowledge base seeded on
startup. The first start downloads the quantized ONNX embedding model (~23 MB) into
`data/onnx-cache`; later starts reuse it.

No Groq key? The app still answers RAG questions with the extracted context (fallback mode).
To use a real model:

```powershell
$env:GROQ_API_KEY = "gsk_..."
$env:GROQ_MODEL = "openai/gpt-oss-20b"
.\mvnw.cmd spring-boot:run
```

## Full stack with Docker (MySQL + Kafka)

```powershell
Copy-Item .env.example .env
# edit .env: set JWT_SECRET (>= 32 chars) and optionally GROQ_API_KEY
docker compose up --build
```

This starts MySQL 8, Kafka (KRaft, no ZooKeeper), and the app on http://localhost:8080 with the
`docker` Spring profile:
- MySQL for users/history/ingestion catalog
- Kafka topics `document.ingested` and `query.processed`, consumed into the analytics log
- Vector store snapshot persisted in the `app-data` volume

## Configuration

All settings have defaults; override with environment variables.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PORT` | `8080` | HTTP port (Render sets this automatically) |
| `SPRING_PROFILES_ACTIVE` | `local` | `docker` = MySQL + Kafka; `render` = H2 file + local events |
| `APP_DATA_DIR` | `./data` (`/tmp` on Render) | Vector store snapshot, ONNX cache, H2 files |
| `GROQ_API_KEY` | - | OpenAI-compatible chat provider key |
| `GROQ_MODEL` | `openai/gpt-oss-20b` | Chat model id |
| `GROQ_BASE_URL` | `https://api.groq.com/openai/v1` | Any OpenAI-compatible endpoint |
| `JWT_SECRET` | ephemeral locally | HS256 signing key, at least 32 bytes (required in Docker/Render profiles) |
| `JWT_EXPIRATION_MS` | `86400000` | Token lifetime |
| `ALLOWED_ORIGINS` | localhost origins | Comma-separated CORS origins or `*` |
| `RAG_TOP_K` | `5` | Chunks retrieved per query |
| `RAG_SIMILARITY_FLOOR` | `0.35` | Minimum score to route to RAG |
| `EMBEDDING_MODEL_PATH` | Hugging Face URL | ONNX model resource (`file:`, `classpath:`, URL) |
| `KAFKA_ENABLED` | `false` | Use Kafka instead of the in-process event transport |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `SEED_DEMO_DATA` | `true` | Seed the ACME Cloud demo documents |
| `REQUIRE_AUTH` | `true` | Require JWT on API routes (health/auth stay public) |

## API

Public: `GET /api/health`, `GET /api/ping`, `POST /api/auth/register`, `POST /api/auth/login`,
`GET /` (dashboard). Everything else needs `Authorization: Bearer <token>`.

```bash
# Register (returns a JWT)
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"demo_user","password":"Password1"}'

# Ingest a document
curl -X POST http://localhost:8080/api/ingest \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"sourceId":"refund-policy.md","content":"Refunds are accepted within 14 days."}'

# Ask a question (conversationId is optional; omit it to start a conversation)
curl -X POST http://localhost:8080/api/query \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"query":"What is the refund window?","conversationId":"conv-1"}'

# Other endpoints
GET /api/query/history/{conversationId}   # one conversation
GET /api/query/history?page=0&size=20     # paginated history for the current user
GET /api/query/test-retrieval?query=...   # ranked chunks + scores, no LLM call
GET /api/documents                       # ingestion catalog
GET /api/events?type=query.processed      # analytics event log
GET /api/auth/me
```

`POST /api/query` returns:

```json
{
  "answer": "...",
  "intentUsed": "RAG_QUERY",
  "providerUsed": "groq",
  "fallbackTriggered": false,
  "conversationId": "conv-1",
  "sources": [
    { "sourceId": "refund-policy.md", "chunkIndex": 0, "score": 0.71, "snippet": "Refunds are..." }
  ]
}
```

## Testing

```powershell
.\mvnw.cmd test
```

The suite covers JWT round-trips and tampering, the LLM fallback and event logging, and full HTTP
integration tests (register -> auth -> ingest -> query -> history -> events) against a random port
using a deterministic offline embedding model, so it needs no ONNX weights or network.

## Deployment (Render)

The included `Dockerfile` builds a small multi-stage image:

- Maven/Temurin 21 build stage
- Temurin 21 JRE runtime, non-root user
- Quantized ONNX model baked in at `/app/models/model.onnx`
- `render` profile by default: H2 file database and in-process events in `/app/data`

Create a **Web Service** from this repository with:

| Setting | Value |
| --- | --- |
| Runtime | Docker |
| Dockerfile path | `./Dockerfile` |
| Health check path | `/api/health` |
| Plan | Free |

Environment variables:

```
SPRING_PROFILES_ACTIVE=render
JWT_SECRET=<random 32+ byte secret>
GROQ_API_KEY=<optional>
ALLOWED_ORIGINS=*
SEED_DEMO_DATA=true
```

Render's free tier has no managed MySQL or Kafka, so the deployed demo uses H2 (MySQL mode) and
the in-process event transport; the Kafka and MySQL paths are exercised by Docker Compose. Free
instances also have an ephemeral disk and sleep when idle, so data resets on redeploy - this is a
demo deployment, not a durable production database.

## Project layout

```
src/main/java/com/example/AI_microservices
  config/        security, JWT, CORS, Kafka, vector store, embedding
  controller/    auth, ingestion, query/history, events, system health
  embedding/     ONNX Runtime embedding model (tokenizer + mean pooling)
  event/         Kafka event records
  exception/     global JSON error handling
  model/         JPA entities and API records
  repository/    Spring Data JPA repositories
  service/       RAG pipeline, retrieval, intent routing, LLM router,
                 event publishers/consumers, chat history, demo seeding
src/main/resources
  application.yml, application-docker.yml, application-render.yml
  onnx/all-MiniLM-L6-v2/tokenizer.json
  static/index.html   # dashboard
```

## Notes and limitations

- Embeddings run locally with ONNX Runtime; the chat completion needs an external
  OpenAI-compatible provider (Groq by default).
- The vector store is the in-memory `SimpleVectorStore` with file snapshots - right-sized for a
  demo, not a distributed vector database.
- H2 is used for local zero-config runs and the free Render deployment; MySQL is the
  Docker/production profile.
- Kafka consumers only activate when `KAFKA_ENABLED=true` (the `docker` profile does this).
