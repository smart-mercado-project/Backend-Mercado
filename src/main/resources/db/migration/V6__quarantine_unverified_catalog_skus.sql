-- Keep historical references while preventing unverified shopper descriptions from being reused.
UPDATE skus
SET active = FALSE, updated_at = CURRENT_TIMESTAMP
WHERE catalog_status = 'PROVISIONAL'
  AND external_source_code IS NULL
  AND active = TRUE;
