-- Standardize all 5 cover letter templates to client-approved US Letter / 1-inch / Calibri baseline
-- and invalidate previously cached export bytes so existing letters re-render with the new standard.

UPDATE cover_letter.cover_letter_templates
SET
  description = CASE code
    WHEN 'MODERN_PROFESSIONAL' THEN 'Balanced Calibri typography, 1-inch US Letter margins, and structured business-letter spacing engineered for maximum readability and ATS parsing.'
    WHEN 'ATS_CLASSIC' THEN 'Pairs 1-to-1 with ATS Modern Professional resumes, featuring centered header details, Calibri typography, and 1-inch US Letter margins.'
    WHEN 'MINIMAL_CLEAN' THEN 'Zero decorative clutter with high-contrast black-and-slate hierarchy, Calibri typography, and crisp hairline divider.'
    WHEN 'EXECUTIVE_LUXURY' THEN 'Designed for senior engineers, directors, and leadership roles with authoritative editorial polish and standardized 1-inch US Letter Calibri formatting.'
    WHEN 'CREATIVE_PROFESSIONAL' THEN 'Delivers strong visual personality for product, design-engineering, and startup candidates while staying 100% ATS-linear on a single US Letter page.'
    ELSE description
  END,
  preview_config = jsonb_set(
    jsonb_set(
      jsonb_set(
        jsonb_set(
          jsonb_set(
            jsonb_set(
              jsonb_set(
                preview_config,
                '{fontFamily}', '"Calibri"'::jsonb
              ),
              '{headingFontFamily}', '"Calibri"'::jsonb
            ),
            '{nameFontSizePt}', '22'::jsonb
          ),
          '{contactFontSizePt}', '10'::jsonb
        ),
        '{bodyFontSizePt}', '11'::jsonb
      ),
      '{lineSpacing}', '1.15'::jsonb
    ),
    '{marginPt}', '72'::jsonb
  ) || '{"paragraphSpacingPt":8,"pageSize":"LETTER","textAlign":"LEFT","density":"COMFORTABLE"}'::jsonb,
  updated_at = now();

-- Mark cached export blobs stale so the next download transparently re-renders using the new formatting standard.
UPDATE cover_letter.cover_letter_exports
SET content_bytes = NULL, status = 'STALE', updated_at = now()
WHERE content_bytes IS NOT NULL;
