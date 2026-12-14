-- LI-27a: operator-run aggregate-only PostgreSQL diagnostic.
-- Run using a read-only role, off peak. No product identifiers or documents returned.
-- EXPLAIN ANALYZE executes SELECTs; it does not simulate API served-marker writes.
-- Do not run against production without operator authorization.
BEGIN TRANSACTION READ ONLY;
SET LOCAL statement_timeout = '5s';
SET LOCAL lock_timeout = '1s';

SELECT count(*) AS catalog_rows,
       count(*) FILTER (WHERE NOT "Retired") AS active_rows,
       count(*) FILTER (WHERE NOT "Retired" AND
         "Document"->>'nutritionClassification' IN ('food','drink','edible_oil_fat') AND
         nullif(btrim("Document"->>'nutritionClassificationEvidence'),'') IS NOT NULL)
         AS active_with_classification_evidence
FROM catalog.products;

-- Compare shallow and deep browse at the actual catalog cardinality.
EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, SUMMARY ON)
SELECT "Barcode", "Document", "Version", "UpdatedAt", "Served"
FROM catalog.products
WHERE NOT "Retired"
ORDER BY "Barcode"
LIMIT 101;

EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, SUMMARY ON)
SELECT "Barcode", "Document", "Version", "UpdatedAt", "Served"
FROM catalog.products
WHERE NOT "Retired"
ORDER BY "Barcode"
OFFSET 10000 LIMIT 101;

-- Representative text predicate (no raw product data returned by EXPLAIN).
EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, SUMMARY ON)
SELECT "Barcode", "Document", "Version", "UpdatedAt", "Served"
FROM catalog.products
WHERE NOT "Retired" AND
 ("Barcode" LIKE '%protein%' OR "SearchName" LIKE '%protein%' OR "SearchBrand" LIKE '%protein%')
ORDER BY "Barcode"
LIMIT 101;

ROLLBACK;
