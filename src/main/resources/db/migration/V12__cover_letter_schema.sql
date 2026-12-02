CREATE SCHEMA IF NOT EXISTS cover_letter;

CREATE TABLE cover_letter.cover_letter_templates (
  code           VARCHAR(50) PRIMARY KEY,
  name           VARCHAR(100) NOT NULL,
  badge          VARCHAR(100),
  tagline        VARCHAR(200) NOT NULL DEFAULT '',
  description    VARCHAR(500) NOT NULL DEFAULT '',
  category       VARCHAR(40) NOT NULL DEFAULT 'MODERN',
  supports_ats   BOOLEAN NOT NULL DEFAULT true,
  active         BOOLEAN NOT NULL DEFAULT true,
  sort_order     INTEGER NOT NULL DEFAULT 0,
  is_premium     BOOLEAN NOT NULL DEFAULT false,
  preview_config JSONB NOT NULL DEFAULT '{}',
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  version        BIGINT NOT NULL DEFAULT 0
);

INSERT INTO cover_letter.cover_letter_templates (
  code, name, badge, tagline, description, category, supports_ats, active, sort_order, is_premium, preview_config
)
VALUES
  (
    'MODERN_PROFESSIONAL',
    'Modern Professional',
    'Most Popular',
    'Clean left-aligned header with crisp sky-blue accent divider matching our Live Preview.',
    'Balanced typography, clean contact metadata bar, and structured business-letter spacing engineered for maximum readability and ATS parsing.',
    'MODERN',
    true,
    true,
    1,
    false,
    '{"layoutStyle":"MODERN_ACCENT","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#0284C7","secondaryColor":"#0F172A","headerAlignment":"LEFT","dividerStyle":"ACCENT_LINE","density":"COMFORTABLE"}'::jsonb
  ),
  (
    'ATS_CLASSIC',
    'ATS Classic',
    'Best for ATS',
    'Centered uppercase candidate header with authoritative navy accent rule.',
    'Pairs 1-to-1 with ATS Modern Professional resumes, featuring centered contact details and crisp executive business-letter margins.',
    'ATS',
    true,
    true,
    2,
    false,
    '{"layoutStyle":"ATS_MODERN_PRO","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#1E4E79","secondaryColor":"#111827","headerAlignment":"CENTER","dividerStyle":"ACCENT_LINE","density":"COMFORTABLE"}'::jsonb
  ),
  (
    'MINIMAL_CLEAN',
    'Minimal Clean',
    'Pure ATS',
    'Pure monochrome single-column letter built for strict ATS and corporate portals.',
    'Zero decorative clutter with high-contrast black-and-slate hierarchy and crisp hairline divider.',
    'ATS',
    true,
    true,
    3,
    false,
    '{"layoutStyle":"SINGLE_COLUMN_CLASSIC","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#111827","secondaryColor":"#374151","headerAlignment":"LEFT","dividerStyle":"THIN_LINE","density":"COMFORTABLE"}'::jsonb
  ),
  (
    'EXECUTIVE_LUXURY',
    'Executive Luxury',
    'Executive',
    'Refined serif leadership header paired with navy-and-gold double structural rules.',
    'Designed for senior engineers, directors, and leadership roles seeking authoritative editorial polish.',
    'EXECUTIVE',
    true,
    true,
    4,
    false,
    '{"layoutStyle":"EXECUTIVE_SERIF","fontFamily":"Helvetica","headingFontFamily":"Times-Roman","accentColor":"#1E293B","secondaryColor":"#B45309","headerAlignment":"CENTER","dividerStyle":"DOUBLE_RULE","density":"SPACIOUS"}'::jsonb
  ),
  (
    'CREATIVE_PROFESSIONAL',
    'Creative Professional',
    'Recommended',
    'Fresh two-tone teal header band with modern sans-serif typography.',
    'Delivers strong visual personality for product, design-engineering, and startup candidates while remaining 100% ATS-linear.',
    'CREATIVE',
    true,
    true,
    5,
    false,
    '{"layoutStyle":"TWO_TONE_BANNER","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#0D9488","secondaryColor":"#134E4A","headerAlignment":"LEFT","dividerStyle":"SOFT_TINT","density":"COMFORTABLE"}'::jsonb
  )
ON CONFLICT (code) DO UPDATE SET
  name = EXCLUDED.name,
  badge = EXCLUDED.badge,
  tagline = EXCLUDED.tagline,
  description = EXCLUDED.description,
  category = EXCLUDED.category,
  supports_ats = EXCLUDED.supports_ats,
  active = EXCLUDED.active,
  sort_order = EXCLUDED.sort_order,
  is_premium = EXCLUDED.is_premium,
  preview_config = EXCLUDED.preview_config,
  updated_at = now();

CREATE TABLE cover_letter.cover_letters (
  id                     UUID PRIMARY KEY,
  user_id                UUID NOT NULL,
  title                  VARCHAR(150) NOT NULL,
  type                   VARCHAR(16) NOT NULL CHECK (type IN ('SCRATCH', 'FROM_RESUME', 'IMPORTED', 'IMPROVED')),
  status                 VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  template_code          VARCHAR(50) NOT NULL REFERENCES cover_letter.cover_letter_templates (code),
  current_version_id     UUID NOT NULL,
  current_content        JSONB NOT NULL,
  schema_version         INTEGER NOT NULL DEFAULT 1,
  target_role            VARCHAR(150),
  target_job_description TEXT,
  target_job_url         VARCHAR(500),
  source_resume_id       UUID,
  source_file_id         UUID,
  ats_score              INTEGER CHECK (ats_score BETWEEN 0 AND 100),
  last_analyzed_at       TIMESTAMPTZ,
  ai_change_log          JSONB NOT NULL DEFAULT '[]',
  deleted_at             TIMESTAMPTZ,
  created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
  version                BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX cover_letters_owner_idx
  ON cover_letter.cover_letters (user_id, updated_at DESC)
  WHERE deleted_at IS NULL;

CREATE TABLE cover_letter.cover_letter_versions (
  id              UUID PRIMARY KEY,
  cover_letter_id UUID NOT NULL REFERENCES cover_letter.cover_letters (id) ON DELETE CASCADE,
  number          INTEGER NOT NULL,
  content         JSONB NOT NULL,
  schema_version  INTEGER NOT NULL DEFAULT 1,
  reason          VARCHAR(20) NOT NULL,
  created_by      UUID NOT NULL,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (cover_letter_id, number)
);

CREATE OR REPLACE FUNCTION cover_letter.reject_version_update()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
  RAISE EXCEPTION 'Cover letter versions are immutable';
END;
$$;

CREATE TRIGGER immutable_cover_letter_version
BEFORE UPDATE ON cover_letter.cover_letter_versions
FOR EACH ROW
EXECUTE FUNCTION cover_letter.reject_version_update();

CREATE TABLE cover_letter.cover_letter_exports (
  id              UUID PRIMARY KEY,
  owner_id        UUID NOT NULL,
  cover_letter_id UUID NOT NULL REFERENCES cover_letter.cover_letters (id) ON DELETE CASCADE,
  version_id      UUID NOT NULL REFERENCES cover_letter.cover_letter_versions (id),
  template_code   VARCHAR(50) NOT NULL,
  format          VARCHAR(8) NOT NULL,
  file_id         UUID NOT NULL,
  status          VARCHAR(16) NOT NULL DEFAULT 'READY',
  file_name       VARCHAR(255) NOT NULL DEFAULT 'cover-letter.pdf',
  mime_type       VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
  file_size       BIGINT NOT NULL DEFAULT 0,
  sha256          VARCHAR(64) NOT NULL DEFAULT '',
  content_bytes   BYTEA,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  version         BIGINT NOT NULL DEFAULT 0,
  UNIQUE (version_id, template_code, format)
);
