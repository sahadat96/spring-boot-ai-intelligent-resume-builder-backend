UPDATE resume.resume_templates
SET active = false, updated_at = now()
WHERE code = 'CLASSIC_ACADEMIC';

UPDATE resume.resume_templates SET sort_order = 2, updated_at = now() WHERE code = 'MINIMAL_ATS';
UPDATE resume.resume_templates SET sort_order = 3, updated_at = now() WHERE code = 'MODERN_PROFESSIONAL';
UPDATE resume.resume_templates SET sort_order = 4, updated_at = now() WHERE code = 'EXECUTIVE_LUXURY';
UPDATE resume.resume_templates SET sort_order = 5, updated_at = now() WHERE code = 'SILICON_VALLEY';
UPDATE resume.resume_templates SET sort_order = 6, updated_at = now() WHERE code = 'CREATIVE_PROFESSIONAL';

INSERT INTO resume.resume_templates (
  code, name, badge, tagline, description, category, supports_ats, active, sort_order, is_premium, preview_config
)
VALUES (
  'ATS_MODERN_PROFESSIONAL',
  'ATS Modern Professional',
  'Best for ATS',
  'Executive navy-accent ATS template featuring centered uppercase header, categorized 2-column technical skills, and right-aligned dates.',
  'Signature flagship layout matching executive technical standards: centered bold uppercase name & headline, crisp navy divider rules, categorized technical skills grid, right-aligned experience dates, and clean footer pagination.',
  'ATS',
  true,
  true,
  1,
  false,
  '{"layoutStyle":"ATS_MODERN_PRO","fontFamily":"Helvetica","headingFontFamily":"Helvetica","accentColor":"#1E4E79","secondaryColor":"#111827","headerAlignment":"CENTER","dividerStyle":"ACCENT_LINE","density":"COMFORTABLE","supportsCustomColor":true}'::jsonb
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
