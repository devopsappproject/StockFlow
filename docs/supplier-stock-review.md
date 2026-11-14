# Supplier and stock review

Scope: SAD-11, SAD-12, SAD-13, SAD-14 and SAD-16 (5 of Anass's 8 assigned tickets).

- `/fournisseurs`: filter by name and sort A-Z/Z-A, including archived records.
- `/fournisseurs/nouveau`: create with required name/email and contact validation.
- `/fournisseurs/{id}`: supplier contacts, related products and order references/statuses.
- Edit uses the same validation as create. Archive preserves the record and previous orders; pending or validated orders prevent archival.
- `/stock`: entry adds a strictly positive quantity; adjustment sets the counted stock (zero permitted) and requires a reason. Each update records the signed difference, timestamp, authenticated username and operation type atomically. A pessimistic product lock serializes concurrent stock changes.

## Integration boundary

Product and order entities/repositories are minimal dependencies only. No product creation or order lifecycle screens are included. Coordinate these shared model names with the other contributors before merging. When order creation is implemented, it must reject archived suppliers and coordinate its transaction with supplier archival.

A fresh database has no products: the stock form deliberately shows an empty state. To test stock manually, populate a supplier and a product in a disposable database using the repositories (see `SupplierStockTest.produit`), or integrate the future product module. Do not seed production data.

## Verification

Java 21, `mvn test`: 26 tests pass, including supplier validation, creation, editing, linked-product rendering, active-order archive rejection, retention of completed orders, entry and adjustment audit records, invalid quantities/reasons, overflow, authentication and role checks.

Tests use H2 in PostgreSQL compatibility mode. PostgreSQL/Docker and concurrent database lock behavior have not been integration-tested. No claim is made that SAD-15, SAD-17 or SAD-25 is complete.
