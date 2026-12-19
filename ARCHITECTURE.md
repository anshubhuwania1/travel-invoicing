# Architecture

`web` (HTTP only) → `service` (rules, DB transaction boundaries) → `repository` → H2. `dto` holds request and
response shapes, `model` the entities. Flyway owns the schema: `src/main/resources/db/migration`.

## Tables and models

| Data | Stored as |
|---|---|
| Identity, type, currency, total, dates | Columns on `transactions`; `external_id` is UNIQUE |
| Taxes | `transaction_tax_line` (name, nullable rate, amount) |
| Fees on the transaction | `transaction_fee_line` (name, amount) |
| Flight origin/destination, fare, coupons with flight number | `metadata` JSON, checked by `FlightMetadata` |
| Hotel name, address, stay, extras | `metadata` JSON, checked by `HotelMetadata` |
| Rail legs | `metadata` JSON, checked by `RailMetadata` |
| Navan trip fee, agent call fee | Own `transactions` row of type `navan_fee`; `NavanFeeMetadata` limits `fee_kind` |
| Invoice | `invoice`, `invoice_line`, `invoice_line_tax`, `invoice_line_fee` |

**Why JSON for type-specific data.** The shapes differ by type and no endpoint filters on them. Child tables would
add at least four tables, and again as many for snapshots. The JSON is not untyped: each type has a Java record
that must parse and validate before anything is stored. The cost is that "find bookings on BA982" has no index. If
that is needed, add an indexed `flight_coupon` table, backfill it from the JSON and keep the API unchanged.

**Money** is `BigDecimal` in `DECIMAL(19,4)`, never floating point, including decimals inside `metadata`.

## `external_id` uniqueness and concurrent POSTs

The UNIQUE constraint is the guarantee. A lookup before the insert only answers ordinary retries cheaply. When two
POSTs overlap, the second waits on the first's index entry, fails the constraint, and rolls back completely
(header and lines are one DB transaction). The service then reads the winner's id in a new transaction and returns 409.

## Invoice snapshot

Creating an invoice copies type, totals, tax lines, fee lines and metadata into the `invoice_line*` tables. Reads use
only those tables. `invoice_line.transaction_id` is kept for provenance and to answer "is this billed?"; it is not
mapped as an association, so code cannot drift into a live join. Rollups are derived from the frozen lines.

The risky race is a transaction edited *while* it is being invoiced. Both sides lock the transaction row first:

- Invoice create/PATCH locks its transactions, then copies. One query
  locks them all in id order, so two invoices cannot deadlock.
- Transaction PATCH/DELETE locks the row, then checks `invoice_line`, and returns 409 if billed.

Invoice PATCH/DELETE locks the invoice row before any transactions. The foreign key from `invoice_line` to
`transactions` is a backstop against deleting a billed transaction.

**One invoice per set of transactions.** Invoices may share transactions, for example a flight on its own and the same flight
within a trip, but the exact same set cannot be invoiced twice. `invoice.transaction_set_hash` (SHA-256 of the sorted
ids) is UNIQUE, so order does not matter and the database enforces it. A retried `POST /invoices` therefore gets a 409
with the first invoice's id instead of creating another. The trade-off is that a shared transaction counts in the
total of every invoice it is on, so adding up invoices can count it more than once.

A response is built from several queries, so reads run at `REPEATABLE_READ`. Otherwise a PATCH committing between them
could pair an old total with new lines. They take no locks and do not block writers.

## High volume

**What breaks first: writes to the same row.** Overlapping PATCHes of one transaction, or invoices sharing one, queue
on its row lock, each holding a pooled connection (10 by default). Duplicate POSTs queue the same way, but only while the
first insert is uncommitted. Writes are short transactions with no remote calls, and waiting is capped at 5 seconds,
then 503. Different bookings do not block each other.

**Lists** use a cursor on `(created_at, id)` with a matching index, always with a SQL row limit (default 50, max 100). Any
page is an index range read: on 100,000 rows, H2's plan visits 51 for a page of 50, with no sort. `OFFSET` would read
and discard every earlier row. Tax and fee lines load in one batch query each per page, not per row. Invoice lists
return headers only. The cursor runs newest first, so new rows never shift later pages.

| Lookup | Index |
|---|---|
| Transaction or invoice by id | Primary keys |
| Duplicate check | `uq_transactions_external_id` |
| Is this transaction on an invoice? | `ix_invoice_line_transaction` |
| Is this set already invoiced? | `uq_invoice_transaction_set` |
| Lines of an invoice | `uq_invoice_line_transaction`, led by `invoice_id` |
| List pages | `ix_transactions_page`, `ix_invoice_page` |

**Next limit: H2 itself.** It is one process on one disk, chosen so a reviewer can run this with one command. Running
several API instances needs Postgres. The locking and constraints carry over; the migration needs small type changes
(`JSON` to `JSONB`), and the concurrency tests should be rerun there.
