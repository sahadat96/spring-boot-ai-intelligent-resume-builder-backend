ALTER TABLE resume.resume_templates
  ADD COLUMN IF NOT EXISTS tagline VARCHAR(200) NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS description VARCHAR(500) NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS category VARCHAR(40) NOT NULL DEFAULT 'ATS',
  ADD COLUMN IF NOT EXISTS sort_order INTEGER NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS is_premium BOOLEAN NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS preview_config JSONB NOT NULL DEFAULT '{}';

INSERT INTO resume.resume_templates (
  code, name, badge, tagline, description, category, supports_ats, active, sort_order, is_premium, preview_config
)
VALUES
  (
    'MINIMAL_ATS',
    'Minimal ATS',
    'Best for ATS',
    'Pure single-column monochrome layout engineered for maximum ATS parsing accuracy.',
    'Zero visual distractions with high-contrast section headers, standard Helvetica typography, and strict chronological reading order.',
    'ATS',
    true,
    true,
    1,
    false,
    '{"layoutStyle":"SINGLE_COLUMN_CLASSIC","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#111827","secondaryColor":"#374151","headerAlignment":"LEFT","dividerStyle":"THIN_LINE","density":"COMFORTABLE","supportsCustomColor":true}'::jsonb
  ),
  (
    'MODERN_PROFESSIONAL',
    'Modern Professional',
    'Most Popular',
    'Clean, professional, and ATS-friendly with subtle sky-blue section accents.',
    'Balanced white space, crisp sans-serif hierarchy, left accent rule on headers, and scannable bullet spacing ideal for mid-career and tech roles.',
    'MODERN',
    true,
    true,
    2,
    false,
    '{"layoutStyle":"MODERN_ACCENT","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#0284C7","secondaryColor":"#0F172A","headerAlignment":"LEFT","dividerStyle":"ACCENT_LINE","density":"COMFORTABLE","supportsCustomColor":true}'::jsonb
  ),
  (
    'EXECUTIVE_LUXURY',
    'Executive Luxury',
    'Executive',
    'Refined serif leadership typography paired with navy-and-slate structural rules.',
    'Built for senior engineers, engineering managers, and directors who want authoritative classic serif headings while maintaining full ATS compatibility.',
    'EXECUTIVE',
    true,
    true,
    3,
    false,
    '{"layoutStyle":"EXECUTIVE_SERIF","fontFamily":"Helvetica","headingFontFamily":"Times-Roman","accentColor":"#1E293B","secondaryColor":"#B45309","headerAlignment":"CENTER","dividerStyle":"DOUBLE_RULE","density":"SPACIOUS","supportsCustomColor":true}'::jsonb
  ),
  (
    'SILICON_VALLEY',
    'Silicon Valley',
    'Best for Tech',
    'High-density software & cloud engineering format placing skills and impact front and center.',
    'Compact margins fit rich technical project bullets, cloud stack skills, and GitHub links cleanly onto one high-signal page.',
    'TECH',
    true,
    true,
    4,
    false,
    '{"layoutStyle":"TECH_COMPACT","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#2563EB","secondaryColor":"#1E40AF","headerAlignment":"LEFT","dividerStyle":"ACCENT_BAR","density":"COMPACT","supportsCustomColor":true}'::jsonb
  ),
  (
    'CREATIVE_PROFESSIONAL',
    'Creative Professional',
    'Recommended',
    'Fresh two-tone header band with modern teal typography that remains 100% ATS-linear.',
    'Delivers strong visual personality for product, design-engineering, and startup candidates without multi-column ATS parsing traps.',
    'CREATIVE',
    true,
    true,
    5,
    false,
    '{"layoutStyle":"TWO_TONE_BANNER","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#0D9488","secondaryColor":"#134E4A","headerAlignment":"LEFT","dividerStyle":"SOFT_TINT","density":"COMFORTABLE","supportsCustomColor":true}'::jsonb
  ),
  (
    'CLASSIC_ACADEMIC',
    'Classic Academic',
    'Academic & OPT',
    'Education-first scholarly format highlighting research, GPA, coursework, and projects.',
    'Tailored for university students, OPT/F-1 graduates, and research candidates by elevating Education and Projects ahead of Experience when relevant.',
    'ACADEMIC',
    true,
    true,
    6,
    false,
    '{"layoutStyle":"ACADEMIC_CLASSIC","fontFamily":"Times-Roman","headingFontFamily":"Times-Roman","accentColor":"#1D4ED8","secondaryColor":"#111827","headerAlignment":"CENTER","dividerStyle":"THIN_LINE","density":"COMFORTABLE","supportsCustomColor":true}'::jsonb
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

ALTER TABLE resume.resumes
  ADD COLUMN IF NOT EXISTS target_role VARCHAR(150),
  ADD COLUMN IF NOT EXISTS target_job_description TEXT,
  ADD COLUMN IF NOT EXISTS target_job_url VARCHAR(500),
  ADD COLUMN IF NOT EXISTS source_file_id UUID,
  ADD COLUMN IF NOT EXISTS ats_score INTEGER CHECK (ats_score BETWEEN 0 AND 100),
  ADD COLUMN IF NOT EXISTS last_analyzed_at TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS ai_change_log JSONB NOT NULL DEFAULT '[]';

ALTER TABLE resume.resume_exports
  ADD COLUMN IF NOT EXISTS file_name VARCHAR(255) NOT NULL DEFAULT 'resume.pdf',
  ADD COLUMN IF NOT EXISTS mime_type VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
  ADD COLUMN IF NOT EXISTS file_size BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS sha256 VARCHAR(64) NOT NULL DEFAULT '',
  ADD COLUMN IF NOT EXISTS content_bytes BYTEA;

CREATE INDEX IF NOT EXISTS resumes_owner_updated_idx
  ON resume.resumes (user_id, updated_at DESC)
  WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS resume_exports_owner_idx
  ON resume.resume_exports (owner_id, resume_id, created_at DESC);
