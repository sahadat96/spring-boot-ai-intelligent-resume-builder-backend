INSERT INTO billing.plans (code, name, currency, price_monthly, price_six_month, limits)
VALUES
  ('FREE', 'Free', 'USD', 0, 0, '{"resumeAnalysisPerMonth":1,"aiTailoring":false,"downloads":false}'::jsonb),
  ('PRO', 'Student Pro', 'USD', 1200, 5800, '{"resumeAnalysisPerMonth":-1,"aiTailoring":true,"downloads":true}'::jsonb),
  ('PRO_PLUS', 'Student Pro Plus', 'USD', 1500, 7200, '{"resumeAnalysisPerMonth":-1,"aiTailoring":true,"downloads":true,"priority":true}'::jsonb)
ON CONFLICT (code) DO UPDATE SET
  name = EXCLUDED.name,
  price_monthly = EXCLUDED.price_monthly,
  price_six_month = EXCLUDED.price_six_month,
  limits = EXCLUDED.limits,
  updated_at = now();
