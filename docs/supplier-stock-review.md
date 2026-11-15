# Supplier and stock review

Scope: SAD-11, SAD-12, SAD-13, SAD-14, SAD-15, SAD-16 and SAD-17 (7 of Anass's 8 assigned tickets).

- `/fournisseurs`: filter by name and sort A-Z/Z-A, including archived records.
- `/fournisseurs/nouveau`: create with required name/email and contact validation.
- `/fournisseurs/{id}`: supplier contacts, related products and order references/statuses.
- Edit uses the same validation as create. Archive preserves the record and previous orders; pending or validated orders prevent archival.
- `/stock`: entry adds a strictly positive quantity; adjustment sets the counted stock (zero permitted) and requires a reason. Each update records the signed difference, timestamp, authenticated username and operation type atomically. A pessimistic product lock serializes concurrent stock changes.

## Integration boundary

Product and order entities/repositories are minimal dependencies only. No product creation or order lifecycle screens are included. Coordinate these shared model names with the other contributors before merging. When order creation is implemented, it must reject archived suppliers and coordinate its transaction with supplier archival.

A fresh database has no products: the stock form deliberately shows an empty state. To test stock manually, populate a supplier and a product in a disposable database using the repositories (see `SupplierStockTest.produit`), or integrate the future product module. Do not seed production data.

## Verification

Java 21, `mvn test`: 30 tests pass, including supplier validation, creation, editing, linked-product rendering, active-order archive rejection, retention of completed orders, entry and adjustment audit records, invalid quantities/reasons, overflow, authentication and role checks.

All 30 tests passed on H2 and on a separate PostgreSQL 16 database hosted in Docker. The Docker application also starts successfully against its own PostgreSQL database. Concurrent database lock behavior has not been stress-tested. SAD-25 remains outside this PR.

## Stock exits and history

A stock exit requires a positive quantity and cannot exceed available stock. The stock update, signed audit entry and low-stock check share one transaction and product lock. At or below `seuilAlerte`, one unresolved `AlerteStock` is created if none exists. This minimal dependency has no alert management UI.

`/stock/historique` is read-only and paginated (30 rows), ordered by date then ID descending. Product, movement type, inclusive date range (Africa/Casablanca) and exact user identifier filters combine. No edit or delete HTTP handlers exist.

## Local Docker verification

The standard Dockerfile builds successfully. Local preview uses a compose override mapping the app to 127.0.0.1:8082 because port 8080 was occupied. PostgreSQL is bound to 127.0.0.1:5433. The override is local only; repository defaults remain unchanged. Integration tests use the separate `stockflow_test` database, never the app database.
