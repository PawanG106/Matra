CREATE TABLE catalog_items (
    id                  BIGSERIAL PRIMARY KEY,
    display_name        VARCHAR(160) NOT NULL,
    normalized_name     VARCHAR(160) NOT NULL UNIQUE,
    category            VARCHAR(32)  NOT NULL,
    default_unit        VARCHAR(32)  NOT NULL,
    avg_shelf_life_days INT,
    ai_enriched         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_catalog_items_normalized_name ON catalog_items (normalized_name);
CREATE INDEX idx_catalog_items_display_name_lower ON catalog_items (LOWER(display_name));

CREATE TABLE pantry_items (
    id              BIGSERIAL PRIMARY KEY,
    user_id         UUID          NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    catalog_item_id BIGINT        NOT NULL REFERENCES catalog_items(id),
    quantity        NUMERIC(10,2) NOT NULL CHECK (quantity > 0),
    unit            VARCHAR(32)   NOT NULL,
    expiry_date     DATE,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_pantry_items_user_id ON pantry_items (user_id);
