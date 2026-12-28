# Contract & Policy Renewal Redliner

![Java 21](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring%20AI-1.1.8-6DB33F)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL%2016-pgvector-336791?logo=postgresql&logoColor=white)
![React](https://img.shields.io/badge/React-19%20%2B%20Vite%20%2B%20TS-61DAFB?logo=react&logoColor=0f172a)

Upload two versions of a contract or policy (**v1** vs **v2** renewal) and get a grounded, noise-filtered risk report instead of a generic summary.

## Key Capabilities
- **Filtered Material Changes** — cosmetic rewrites, whitespace tweaks, and section renumbering are hidden by default.
- **Ranked Risk Feed** — categorizes every substantive edit (`PRICING`, `AUTO_RENEWAL`, `LIABILITY`, `TERMINATION`, `PRIVACY_DATA`, `ARBITRATION`, `SLA_SCOPE`, `OTHER`) and scores severity (`LOW` → `CRITICAL`).
- **Side-by-Side Grounded Redline** — exact Myers word-level diff with citations (`v1 p.2 §4 ↔ v2 p.2 §4`), even when clauses move across pages.
- **Deterministic Numeric & Legal Trap Detector** — catches currency, percentage, and duration shifts (`15 days` → `60 days`, `$2,200` → `$2,450`, `2%` → `5%`) plus high-risk legal terms (`binding arbitration`, `class action waiver`, `non-refundable`, `may` → `shall`) independently of the LLM.
- **Multi-Provider AI via Spring AI** — switch seamlessly between `mock` (default, zero API keys), `gemini`, `openai`, and `ollama`.
- **Negotiation Pushback Email & PDF Export** — generates clause-cited clarification emails (`COLLABORATIVE`, `FIRM`, `CONCISE`) and downloadable OpenPDF risk reports.
- **Multi-User Auth & Isolation** — email/password registration & login with HS256 JWT (Spring Security OAuth2 Resource Server) and strict per-user ownership checks on every resource.

---

## Architecture (Funnel Pipeline)

Do cheap, deterministic work first so AI calls are minimal, fast, accurate, and grounded:

```mermaid
flowchart TD
    A["Upload v1 & v2 (PDF / DOCX / TXT)"] --> B["Extract Text + Page Metadata (PDFBox / Tika)"]
    B --> C{"Chars/page >= 30?"}
    C -->|No| D["Mark NEEDS_OCR"]
    C -->|Yes| E["Structure-Aware Clause Segmenter"]
    E --> F["Pass 1: Normalized SHA-256 Hash Match"]
    F -->|Identical / Renumbered| G["Mark UNCHANGED (Skip AI)"]
    F -->|Unmatched| H["Pass 2: 768-dim Embeddings in pgvector + Bipartite Align"]
    H --> I["MODIFIED Candidates"]
    H --> J["ADDED / REMOVED Clauses"]
    I --> K["Pass 3: Word Diff + Numeric & Keyword Trap Detectors"]
    I --> L["Pass 4: Spring AI Structured Classifier + Severity Floor"]
    J --> L
    K --> M["Persist clause_diffs & Compute Overall Risk"]
    L --> M
    M --> N["SSE Progress Stream + Redline UI + Pushback Email + PDF"]
```

### Engineering Highlights
- **Fixed `768`-dim `clause_embeddings` table** keyed by `(clause_id, model_id)` with an HNSW cosine index — switching providers never corrupts existing vectors.
- **Prompt-injection defense:** untrusted contract clauses are wrapped inside XML delimiters (`<base_clause>`, `<target_clause>`) and escaped before reaching the model.
- **Graceful LLM degradation:** malformed structured outputs retry once and fall back to `UNCLASSIFIED` while preserving the raw word diff and deterministic numeric/keyword trap floor.
- **Secure SSE with JWT:** the React SPA streams `/api/comparisons/{runId}/events` using `fetch()` + `ReadableStream` so the `Authorization: Bearer` header is never leaked in URL query strings.
- **Zero-conflict multi-provider profiles:** each Spring profile (`mock`, `gemini`, `openai`, `ollama`) explicitly excludes inactive Spring AI auto-configurations.

---

## Quick Start

### 1. Clone & Configure
```bash
git clone https://github.com/avipednekar/contract-redliner.git
cd contract-redliner
cp .env.example .env
```

### 2. Start PostgreSQL 16 + `pgvector`
```bash
docker compose up -d postgres
```

### 3. Run the Backend (`mock` profile, zero API keys needed)
```bash
cd backend
mvn spring-boot:run
```
- API & Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health check: `http://localhost:8080/actuator/health`
- Pre-seeded demo user (dev): **`demo@redliner.local`** / **`DemoPassword123!`** (includes sample Oak Street Apartment Lease & CloudOps SaaS DPA comparisons).

### 4. Run the Frontend (React + Vite + TypeScript)
```bash
cd frontend
npm install
npm run dev
```
- UI: `http://localhost:5173`

### One-Command Full Stack (Docker Compose)
```bash
docker compose --profile full up --build
```
- UI: `http://localhost:3000`

---

## Switching AI Providers
Set `SPRING_PROFILES_ACTIVE` and the matching credentials in `.env`:

| Profile | Required Env Vars | Default Chat Model | Default Embedding Model (768 dims) |
| :--- | :--- | :--- | :--- |
| `mock` *(default)* | None | `deterministic-rules-v1` | `local-hash-embed-768` |
| `gemini` | `GEMINI_API_KEY` | `gemini-2.5-flash` | `text-embedding-004` |
| `openai` | `OPENAI_API_KEY` | `gpt-4o-mini` | `text-embedding-3-small` (`dimensions=768`) |
| `ollama` | `OLLAMA_BASE_URL` | `llama3.2` | `nomic-embed-text` |

---

## REST & SSE API

| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `POST` | `/api/auth/register` / `/login` | Create account or obtain HS256 JWT |
| `GET` | `/api/auth/me` | Current authenticated user profile |
| `GET` | `/api/system/capabilities` | Active AI provider, model, embedding dim, upload limit |
| `GET/POST` | `/api/agreements` | List or create agreement containers |
| `GET/PATCH/DELETE` | `/api/agreements/{id}` | View, rename, or delete an owned agreement |
| `POST/GET` | `/api/agreements/{id}/versions` | Upload PDF/DOCX/TXT (`multipart/form-data`) or list versions |
| `GET` | `/api/agreements/{id}/versions/{versionId}/clauses` | Inspect segmented clauses and citations |
| `POST` | `/api/comparisons` | Start async diff run (`202 Accepted` + `runId`) |
| `GET` | `/api/comparisons` / `/{runId}` | List runs or inspect status, stats, and overall risk |
| `GET` | `/api/comparisons/{runId}/events` | **SSE stream** pushing live pipeline progress |
| `GET` | `/api/comparisons/{runId}/diffs` | Filter diffs (`?hideCosmetic=true&minSeverity=&category=&changeType=&search=`) |
| `POST` | `/api/comparisons/{runId}/pushback-email` | Draft negotiation/clarification email for selected `diffIds` |
| `GET` | `/api/comparisons/{runId}/export/pdf` | Download printable Redline Risk Report PDF |

---

## Repository Structure

```text
contract-redliner/
├── backend/                  # Spring Boot 3.5.16 (Java 21 bytecode) + Maven
│   ├── src/main/java/com/redliner/
│   │   ├── auth/             # User entity, HS256 JWT, SecurityConfig
│   │   ├── agreement/        # Agreement, DocumentVersion, FileStorage port
│   │   ├── ingestion/        # PDFBox/Tika extractor, ClauseSegmenter, TextNormalizer
│   │   ├── matching/         # HashMatcher, EmbeddingProvider, pgvector repo, BipartiteAligner
│   │   ├── diff/             # WordDiffService, NumericDeltaExtractor, LegalKeywordTrapDetector
│   │   ├── analysis/         # DiffAnalyzer (mock & Spring AI), RiskScorer
│   │   ├── comparison/       # Async pipeline runner, SseBroadcaster, REST controller
│   │   ├── export/           # OpenPDF report builder
│   │   └── common/           # Properties, exception handler, demo seeder
│   ├── src/main/resources/db/migration/V1__initial_schema.sql
│   └── src/test/java/com/redliner/
├── frontend/                 # React 19 + Vite + TypeScript + Tailwind CSS v4
├── samples/                  # Anonymized Lease & SaaS DPA v1/v2 demo pairs
├── docker-compose.yml
└── .env.example
```

---

## Tests & Planted-Trap Evaluation Suite

```bash
cd backend
mvn test
```

Latest verified run: **15/15 passing** (`BUILD SUCCESS`) with Docker running:
- `ClauseSegmenterTest` (2) — page-aware segmentation & renumbering hash invariance
- `NumericDeltaExtractorTest` (3) — currency, percentage, and duration delta detection
- `PlantedTrapEvalTest` (9) — clean renewal, renumbered moved clause, cosmetic edit, notice window shift, pricing creep, dropped warranty, added binding arbitration / class-action waiver, modal verb flip (`may` → `shall`), and deterministic floor overriding LLM downplay
- `RedlinerIntegrationTest` (1) — full end-to-end **Testcontainers** test against `pgvector/pgvector:pg16` (auth, cross-user `404` isolation, upload, Flyway migration, async diff with 768-dim `pgvector` embeddings, pushback email, and `%PDF` export)

Frontend verification:
```bash
cd frontend
npm run build
```

> **Disclaimer:** Automated analysis is for informational review only and does not constitute legal advice.
