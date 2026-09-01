CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Users & Biometric Profiles
CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE user_profiles (
    user_id             UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    current_weight_kg   NUMERIC(5,2) NOT NULL,
    height_cm           NUMERIC(5,2) NOT NULL,
    age                 INT          NOT NULL,
    gender              VARCHAR(16)  NOT NULL, -- MALE | FEMALE | OTHER
    activity_level      VARCHAR(24)  NOT NULL, -- SEDENTARY | LIGHT | MODERATE | ACTIVE | VERY_ACTIVE
    target_weight_kg    NUMERIC(5,2) NOT NULL,
    target_weeks        INT          NOT NULL,
    dietary_preference  VARCHAR(16)  NOT NULL, -- VEG | NON_VEG | VEGAN (Strict Lock)
    daily_calories      INT          NOT NULL,
    daily_protein_g     NUMERIC(6,2) NOT NULL,
    daily_carbs_g       NUMERIC(6,2) NOT NULL,
    daily_fats_g        NUMERIC(6,2) NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 2. Weight Progress Tracking
CREATE TABLE weight_logs (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    weight_kg   NUMERIC(5,2) NOT NULL,
    logged_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_weight_logs_user_time ON weight_logs (user_id, logged_at DESC);

-- 3. Real Nutritional Dataset (IFCT / USDA Hybrid) + pgvector
CREATE TABLE ingredient_catalog (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    canonical_name              VARCHAR(160) NOT NULL UNIQUE,
    dietary_tag                 VARCHAR(16)  NOT NULL, -- VEG | NON_VEG | VEGAN
    default_storage_location    VARCHAR(16)  NOT NULL, -- FRIDGE | FREEZER | PANTRY
    storage_state               VARCHAR(16)  NOT NULL, -- RAW | DRY | COOKED
    default_shelf_life_days     INT          NOT NULL,
    is_high_protein_perishable  BOOLEAN      NOT NULL DEFAULT FALSE, -- Eligible for <60g rescue
    dry_to_cooked_factor        NUMERIC(5,2) NOT NULL DEFAULT 1.00,  -- e.g., 2.50 for Dry Rajma
    calories_per_100g           NUMERIC(6,2) NOT NULL,
    protein_per_100g            NUMERIC(6,2) NOT NULL,
    carbs_per_100g              NUMERIC(6,2) NOT NULL,
    fats_per_100g               NUMERIC(6,2) NOT NULL,
    embedding                   vector(1536)           -- Semantic ingredient resolution
);
CREATE INDEX idx_catalog_embedding ON ingredient_catalog
    USING hnsw (embedding vector_cosine_ops);

-- 4. FIFO Kitchen Inventory Batches
CREATE TABLE inventory_batches (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id              UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ingredient_id        UUID         NOT NULL REFERENCES ingredient_catalog(id),
    storage_location     VARCHAR(16)  NOT NULL, -- FRIDGE | FREEZER | PANTRY
    initial_grams        NUMERIC(8,2) NOT NULL CHECK (initial_grams > 0),
    remaining_grams      NUMERIC(8,2) NOT NULL CHECK (remaining_grams >= 0),
    purchase_date        DATE         NOT NULL,
    expected_expiry_date DATE         NOT NULL,
    status               VARCHAR(16)  NOT NULL, -- ACTIVE | DEPLETED | DISCARDED
    version              BIGINT       NOT NULL DEFAULT 0,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
-- Critical FIFO index: oldest expiry first among ACTIVE stock
CREATE INDEX idx_batches_fifo_active
    ON inventory_batches (user_id, ingredient_id, expected_expiry_date ASC, purchase_date ASC)
    WHERE status = 'ACTIVE';

-- 5. Confirmed Meal History & Audit
CREATE TABLE meal_logs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    idempotency_key     VARCHAR(64)  NOT NULL,
    meal_slot           VARCHAR(20)  NOT NULL, -- BREAKFAST | LUNCH | DINNER | POST_WORKOUT
    title               VARCHAR(180) NOT NULL,
    rescue_side_title   VARCHAR(180),
    total_calories      INT          NOT NULL,
    total_protein_g     NUMERIC(6,2) NOT NULL,
    total_carbs_g       NUMERIC(6,2) NOT NULL,
    total_fats_g        NUMERIC(6,2) NOT NULL,
    cooking_steps_json  JSONB        NOT NULL,
    cooked_at           TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, idempotency_key)
);

CREATE TABLE meal_log_items (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    meal_log_id         UUID         NOT NULL REFERENCES meal_logs(id) ON DELETE CASCADE,
    ingredient_id       UUID         REFERENCES ingredient_catalog(id),
    ingredient_name     VARCHAR(160) NOT NULL,
    grams_used          NUMERIC(8,2) NOT NULL,
    weighing_mode       VARCHAR(28)  NOT NULL, -- WEIGH_RAW_DRY | WEIGH_AFTER_SOAK_BOIL | UNTRACKED_BASIC
    is_rescue_item      BOOLEAN      NOT NULL DEFAULT FALSE,
    batch_deductions    JSONB        NOT NULL DEFAULT '[]'::jsonb -- [{batchId, deductedGrams}]
);

-- 6. Smart Grocery List (V1 + V2 Extensible)
CREATE TABLE grocery_items (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ingredient_id   UUID         REFERENCES ingredient_catalog(id),
    item_name       VARCHAR(160) NOT NULL,
    suggested_grams NUMERIC(8,2),
    source          VARCHAR(28)  NOT NULL, -- DEPLETED | DISCARDED | MACRO_GAP_SUGGESTION | MANUAL_BASIC
    dietary_tag     VARCHAR(16)  NOT NULL, -- VEG | NON_VEG | VEGAN
    is_purchased    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
