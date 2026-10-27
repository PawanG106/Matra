# Matra — Deterministic Fridge-to-Macros AI Nutrition Engine

![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot 3.4.3](https://img.shields.io/badge/Spring%20Boot-3.4.3-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Spring AI 1.0.0](https://img.shields.io/badge/Spring%20AI-1.0.0-6DB33F?style=flat-square&logo=spring&logoColor=white)
![PostgreSQL 16 + pgvector](https://img.shields.io/badge/PostgreSQL%2016-pgvector-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Redis 7](https://img.shields.io/badge/Redis-7-DC382D?style=flat-square&logo=redis&logoColor=white)
![React 18](https://img.shields.io/badge/React-18-61DAFB?style=flat-square&logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-5.7-3178C6?style=flat-square&logo=typescript&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind%20CSS-3.4-06B6D4?style=flat-square&logo=tailwindcss&logoColor=white)

Matra is a full-stack kitchen inventory and macro-targeted meal engine that generates recipes strictly from your active Fridge, Freezer, and Pantry batches—never from hallucinated ingredients or LLM-estimated nutrition math. Every AI-generated meal passes through deterministic IFCT/USDA catalog verification, dry-to-cooked state scaling, `<60g` leftover protein rescue, and atomic FIFO inventory deduction.

---

## Core Engineering Highlights

- **Self-Growing AI Ingredient Catalog & Zone-Reactive Shelf Life (`CatalogEnrichmentService`, `POST /api/v1/ingredients/ai-enrich`):** Starts with a 47-item IFCT/USDA seed (`V2`) and dynamically expands whenever a user searches for an uncataloged item or variant (e.g., *"Lettuce"*, *"Chocolate Peanut Butter"*). Uses `AiProviderRouter` + `BeanOutputConverter<T>` with Atwater physiological sanity guards (`protein + carbs + fats <= 105g/100g` and Atwater drift `<= 50 kcal`) to estimate per-100g macros, dietary tags (`VEG | NON_VEG | VEGAN`), default storage zone (`FRIDGE | FREEZER | PANTRY`), and zone-aware shelf lives (`shelfLifeDaysByLocation`) that automatically recalculate `Expected Expiry` as users switch between Fridge, Freezer, and Pantry.
- **Plug-and-Play Multi-Provider AI Router & Environment-Aware Rate Limiting (`AiProviderRouter`, `RateLimitService`):** Auto-loads `.env` via `spring.config.import` and switches seamlessly between **Ollama (`llama3.2:1b`)**, **Google Gemini (`gemini-3.1-flash-lite`)**, **AWS Bedrock Converse**, and **OpenAI** via `SPRING_AI_PROVIDER` with lazy `ChatModel` construction. Runs unlimited in `dev` (`MATRA_RATELIMIT_ENABLED=false`) while enforcing Redis-backed UTC daily quotas in `prod` (`1` meal generation per `MealSlot`/day and `3` AI grocery list generations/day).
- **Deterministic Post-LLM Macro Verification (`MealMacroVerifier`):** Prevents LLM math hallucinations by recalculating Calories, Protein, Carbs, and Fats strictly from `ingredient_catalog` per-100g values plus untracked cooking fats (`oil`, `ghee`, `butter` at `9 kcal/g`), clamping requested grams to active stock, attaching `dry_to_cooked_factor` state-aware weighing instructions (`WEIGH_RAW_DRY` vs. `WEIGH_AFTER_SOAK_BOIL`), and surfacing dietary-locked protein shortfall restock suggestions.
- **Two-Stage `<60g` Leftover Protein Rescue & Persistent Active Meal Sessions (`LeftoverRescueService`):** Simulates post-meal FIFO deduction to detect `<60g` high-protein perishable remnants (`Paneer`, `Tofu`, `Curd (Dahi)`) and offers a verified low-calorie rescue side dish within the user's remaining calorie budget. Persists unconfirmed meal sessions in Redis (`GET` / `DELETE /api/v1/meals/sessions/active`) across browser navigation and reloads with an inline Dashboard resume banner.
- **Atomic & Idempotent `"Confirm & Cook"` Engine (`MealConfirmService`, `POST /api/v1/meals/confirm`):** Executes inside `@Transactional(isolation = READ_COMMITTED)` with `(user_id, idempotency_key)` deduplication (`Idempotency-Key` header or request body). Acquires `PESSIMISTIC_WRITE` locks on `inventory_batches`, deducts strictly in `expected_expiry_date ASC, purchase_date ASC, id ASC` FIFO order, transitions exhausted batches to `DEPLETED` while queuing smart grocery restocks, writes `batch_deductions` JSONB audit trails, and evicts Redis session and daily macro caches.
- **Closed-Loop Smart Grocery List & Reversible Inventory Restocking (`GroceryService`):** Generates dietary-locked (`VEG | NON_VEG | VEGAN`) weekly restock lists grounded to catalog IDs (`POST /api/v1/grocery/generate-ai`), auto-enriches uncataloged items, and automatically creates (or deletes/undoes on uncheck via `stocked_batch_id` in `V3`) `ACTIVE` FIFO batches in **Fridge**, **Freezer**, or **Pantry** the moment items are checked off as purchased—alongside stock-aware `"Cook Again"` meal history (`POST /api/v1/meals/history/{mealLogId}/prepare`) and the V2 `QuickCommerceProvider` SPI (`BLINKIT`, `ZEPTO`, `AMAZON_NOW`, `INSTAMART`).

---

## System Architecture & Request Lifecycle

Matra separates stateless React UI rendering from transactional Spring Boot domain logic, Redis ephemeral state, and PostgreSQL persistence:

- **Frontend (`frontend/src`):** React 18 + TypeScript + Vite SPA using TanStack React Query (`query-keys.ts`), React Router v7, and Tailwind CSS design tokens (`design-tokens.css`). Authenticates with Bearer JWTs and spans Dashboard (with active session resume banner), Meal Options & Rescue Modal, 3-Zone Inventory, Meal History, Smart Grocery, and Biometrics Profile.
- **Security & Rate Limiting (`config`, `auth`, `ratelimit`):** Stateless `HS256` JWT filter (`JwtAuthenticationFilter`) protecting `/api/v1/**` (with `/api/v1/auth/register`, `/api/v1/auth/login`, `/api/v1/health`, and `/actuator/health` public). `RateLimitService` is a no-op in `dev` and enforces daily UTC quotas in `prod`.
- **AI Meal Generation -> Rescue -> Confirm Lifecycle:**
  1. `POST /api/v1/meals/generate` loads user biometrics, remaining daily macros, and active FIFO inventory; prompts `AiProviderRouter` for structured `LlmMealGenerationResponse`; runs `MealMacroVerifier` to clamp stock, recompute macros, and attach `dry_to_cooked_factor` weighing modes; and caches the session in Redis (`30m` TTL).
  2. `POST /api/v1/meals/{sessionId}/rescue-check` simulates FIFO deduction for the selected option, detects `is_high_protein_perishable` remnants `< 60g`, and attaches a verified `RescueSideDishDto` to the Redis session.
  3. `POST /api/v1/meals/confirm` validates the `Idempotency-Key`, locks matching `inventory_batches` with `PESSIMISTIC_WRITE`, deducts FIFO, queues `DEPLETED` grocery items, persists `meal_logs` + `meal_log_items`, and invalidates Redis session and daily macro summary keys.

### Backend Modules, Redis Keys & PostgreSQL Schema

| Layer | Component / Table / Key Pattern | Responsibility & Details |
| :--- | :--- | :--- |
| **Backend Modules** | `com.matra.auth`, `profile`, `dashboard`, `weight` | JWT auth, Mifflin-St Jeor TDEE/macro calculation, daily macro summary, weight history |
| **Backend Modules** | `com.matra.catalog`, `inventory`, `pantry` | IFCT/USDA search, AI catalog enrichment (`CatalogEnrichmentService`), 3-zone FIFO batch CRUD & discard |
| **Backend Modules** | `com.matra.ai`, `meals` | `AiProviderRouter`, `MealMacroVerifier`, `LeftoverRescueService`, `MealConfirmService`, `MealHistoryService` |
| **Backend Modules** | `com.matra.grocery`, `grocery.spi`, `ratelimit` | Dietary-locked grocery CRUD + AI generation + batch sync, `QuickCommerceProvider` SPI, Redis quota enforcement |
| **Redis Cache & State** | `matra:daily-macros:{userId}:{date}` | Cached daily macro targets, consumed, and remaining breakdown (`TTL: 15m`, evicted on meal confirm/profile/weight update) |
| **Redis Cache & State** | `matra:catalog:search:{query}` | Cached ingredient catalog search results (`TTL: 60m`) |
| **Redis Cache & State** | `matra:meal-session:{sessionId}` & `matra:user-active-meal-session:{userId}` | Persistent active meal options + rescue side dish payload (`TTL: 30m`, deleted on confirm or discard) |
| **Redis Rate Limits** | `matra:ratelimit:meal:{userId}:{utcDate}:{slot}` & `matra:ratelimit:grocery:{userId}:{utcDate}` | Production-only UTC daily counters (`TTL: until UTC midnight`) |
| **Flyway `V1` & `V2`** | `users`, `user_profiles`, `weight_logs`, `ingredient_catalog` | Accounts, biometric macro targets (`VEG`/`NON_VEG`/`VEGAN`), weight history, and 47 seeded IFCT/USDA staples (`vector(1536)` HNSW index) |
| **Flyway `V1`** | `inventory_batches`, `meal_logs`, `meal_log_items` | FIFO batches with partial index `(user_id, ingredient_id, expected_expiry_date ASC, purchase_date ASC) WHERE status = 'ACTIVE'`; idempotent `meal_logs` (`UNIQUE (user_id, idempotency_key)`) + `batch_deductions` JSONB |
| **Flyway `V3`** | `grocery_items` (`stocked_batch_id`) | Links purchased grocery items to created `inventory_batches(id)` (`ON DELETE SET NULL`) for reversible restocking |
| **Flyway `V4`** | `catalog_items`, `pantry_items` | Normalized AI-enriched catalog items and user pantry item records |

---

## Complete `/api/v1/**` API Reference

All endpoints under `/api/v1/**` require `Authorization: Bearer <token>` unless noted as public.

| Domain | Method & Path | Purpose |
| :--- | :--- | :--- |
| **Health** | `GET /api/v1/health` | Public service health check |
| **Auth** | `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET /api/v1/auth/me` | Public registration/login returning JWT; fetch authenticated user |
| **Profile & Weights** | `GET /api/v1/profile`, `PUT /api/v1/profile` | Read or upsert biometrics & dietary preference; recalculates daily macros |
| **Profile & Weights** | `GET /api/v1/dashboard/summary`, `GET /api/v1/weights`, `POST /api/v1/weights` | Daily macro budget vs. consumed/remaining; log & list weight history |
| **Catalog & AI Enrich** | `GET /api/v1/ingredients/search`, `GET /api/v1/ingredients/{id}`, `POST /api/v1/ingredients/ai-enrich` | Search IFCT/USDA catalog, fetch ingredient details, or AI-enrich & persist uncataloged ingredients |
| **3-Zone Inventory** | `GET /api/v1/inventory`, `POST /api/v1/inventory/batches`, `PATCH /api/v1/inventory/batches/{batchId}`, `POST /api/v1/inventory/batches/{batchId}/discard` | 3-zone grouped inventory (`FRIDGE`/`FREEZER`/`PANTRY`) with `<=48h` expiry alerts; add, adjust grams, or discard batches |
| **AI Meals & Rescue** | `POST /api/v1/meals/generate`, `POST /api/v1/meals/{sessionId}/rescue-check`, `GET /api/v1/meals/sessions/active`, `DELETE /api/v1/meals/sessions/active` | Generate verified meal options, run `<60g` protein rescue check, and recover or discard active Redis sessions |
| **Meal Confirm** | `POST /api/v1/meals/confirm` | Atomic idempotent FIFO deduction, meal logging, and depleted grocery restock queuing |
| **Meal History** | `GET /api/v1/meals/history`, `POST /api/v1/meals/history/{mealLogId}/prepare` | List past cooked meals with missing-stock diff; hydrate `"Cook Again"` session |
| **Smart Grocery** | `GET /api/v1/grocery`, `POST /api/v1/grocery`, `POST /api/v1/grocery/generate-ai`, `PATCH /api/v1/grocery/{id}/toggle`, `DELETE /api/v1/grocery/{id}`, `DELETE /api/v1/grocery/purchased` | Grouped grocery list, manual add, dietary-locked AI generation, toggle (with reversible inventory batch creation), and cleanup |

*(Additional internal catalog/pantry endpoints are also exposed at `/api/catalog/search` and `/api/pantry/items`.)*

---

## Local Setup, `.env` Matrix & Test Suite Guide

### Prerequisites

- **Java 21** (JDK 21) & **Maven 3.9+**
- **Node.js 20+** & **npm**
- **Docker Desktop** (for PostgreSQL 16 + `pgvector` and Redis 7)
- **Ollama** (optional, default local AI provider with `llama3.2:1b`)

### 1. Start Infrastructure (PostgreSQL 16 + pgvector & Redis 7)

From the repository root:

```bash
docker compose up -d --wait
```

This starts `matra-postgres` on host port `5433` and `matra-redis` on host port `6380`.

### 2. Configure Environment (`.env`)

Copy `.env.example` to `.env` at the repository root:

```bash
cp .env.example .env
```

Set `SPRING_PROFILES_ACTIVE=dev` for unlimited local AI calls (`MATRA_RATELIMIT_ENABLED=false`) or `SPRING_PROFILES_ACTIVE=prod` to enforce Redis daily quotas (`MATRA_RATELIMIT_ENABLED=true`). Choose your AI provider via `SPRING_AI_PROVIDER`:

| Provider (`SPRING_AI_PROVIDER`) | Required / Key `.env` Variables | Default Model |
| :--- | :--- | :--- |
| `ollama` (default in `.env.example`) | `OLLAMA_BASE_URL=http://localhost:11434`, `OLLAMA_CHAT_MODEL` | `llama3.2:1b` |
| `gemini` | `GEMINI_API_KEY`, `GEMINI_BASE_URL`, `GEMINI_CHAT_MODEL` | `gemini-3.1-flash-lite` |
| `bedrock` | `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `BEDROCK_CHAT_MODEL` | `anthropic.claude-3-5-sonnet-20240620-v1:0` |
| `openai` | `OPENAI_API_KEY`, `OPENAI_CHAT_MODEL` | `gpt-4o-mini` |

### 3. Run the Backend

```bash
cd backend
mvn spring-boot:run
```

Flyway automatically applies migrations `V1` through `V4` on startup. The API listens on `http://localhost:8080`.

### 4. Run the Frontend

```bash
cd frontend
npm install
npm run dev
```

The Vite dev server starts on `http://localhost:5173` (matching `CORS_ALLOWED_ORIGINS`).

### 5. Run the Test Suite

With Docker infrastructure (`matra-postgres` and `matra-redis`) running:

```bash
cd backend
mvn test
```

The backend suite contains **69 integration tests** across **18 test classes** covering auth, biometrics, catalog search & AI enrichment, FIFO batch locking & mutations, deterministic macro verification, `<60g` leftover rescue, idempotent meal confirmation, meal history hydration, closed-loop grocery sync & AI generation, AI provider routing, and `prod` rate limiting.
