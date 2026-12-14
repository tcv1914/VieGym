-- docs/48: thêm domain HEALTH (đánh giá sức khỏe tổng hợp) cho ai_insights.
ALTER TABLE ai_insights DROP CONSTRAINT ck_ai_insights_domain;
ALTER TABLE ai_insights ADD CONSTRAINT ck_ai_insights_domain CHECK (domain IN ('TRAINING', 'NUTRITION', 'HEALTH'));
