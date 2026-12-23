CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Knowledge base (RAG)
CREATE TABLE IF NOT EXISTS books (
    source     TEXT PRIMARY KEY,
    digest     TEXT NOT NULL,
    pages      INT NOT NULL,
    chunks     INT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS chunks (
    id            BIGINT PRIMARY KEY,
    source        TEXT NOT NULL REFERENCES books(source) ON DELETE CASCADE,
    section       TEXT NOT NULL,
    locator       TEXT NOT NULL,
    kind          TEXT NOT NULL,
    body          TEXT NOT NULL,
    search_tokens TEXT NOT NULL,
    fts           TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', search_tokens)) STORED,
    concept_vec   vector(640) NOT NULL,
    dense_vec     vector(1024)
);

CREATE INDEX IF NOT EXISTS idx_chunks_source ON chunks(source);
CREATE INDEX IF NOT EXISTS idx_chunks_kind_section ON chunks(kind, section);
CREATE INDEX IF NOT EXISTS idx_chunks_fts ON chunks USING GIN(fts);
CREATE INDEX IF NOT EXISTS idx_chunks_body_trgm ON chunks USING GIN(body gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_chunks_section_trgm ON chunks USING GIN(section gin_trgm_ops);

-- Workout persistence (aligned with Android Room TrainingDb.java + sync metadata)
CREATE TABLE IF NOT EXISTS workout_sessions (
    date         TEXT PRIMARY KEY,
    template     TEXT NOT NULL DEFAULT '',
    ordinal      INT NOT NULL DEFAULT 0,
    title        TEXT NOT NULL DEFAULT '自由训练',
    volume_grams BIGINT NOT NULL DEFAULT 0,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted      BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS workout_exercise_items (
    id       TEXT PRIMARY KEY,
    date     TEXT NOT NULL REFERENCES workout_sessions(date) ON DELETE CASCADE,
    fig      TEXT NOT NULL,
    goal     TEXT NOT NULL DEFAULT '8-12',
    position INT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_workout_items_date ON workout_exercise_items(date);

CREATE TABLE IF NOT EXISTS workout_set_logs (
    item_id  TEXT NOT NULL REFERENCES workout_exercise_items(id) ON DELETE CASCADE,
    position INT NOT NULL,
    weight   TEXT NOT NULL DEFAULT '',
    reps     TEXT NOT NULL DEFAULT '',
    done     BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (item_id, position)
);

CREATE TABLE IF NOT EXISTS exercise_personal_notes (
    fig        TEXT PRIMARY KEY,
    cue        TEXT NOT NULL DEFAULT '',
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- AI Q&A audit log
CREATE TABLE IF NOT EXISTS coach_logs (
    id               BIGSERIAL PRIMARY KEY,
    kind             TEXT NOT NULL,
    exercise_name    TEXT NOT NULL DEFAULT '',
    question         TEXT NOT NULL,
    mode             TEXT NOT NULL,
    safety_triggered BOOLEAN NOT NULL DEFAULT FALSE,
    response_json    JSONB NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
