# Architecture

The API stores travel bookings (**transactions**) and bills them on **invoices**.

Each request goes through: `web` (HTTP) → `service` (rules) → `repository` (queries) → H2 database.

## 1. Tables and models

Fields that every transaction has are stored in columns. Fields that depend on the type are stored as JSON in the
`metadata` column.

| Data | Stored in |
|---|---|
| Id, `external_id`, type, currency, total, dates | `transactions` |
| Taxes | `transaction_tax_line` |
| Fees | `transaction_fee_line` |
| Flight: origin, destination, fare, coupons with flight number | `metadata`, checked by `FlightMetadata` |
| Hotel: name, address, dates, extras | `metadata`, checked by `HotelMetadata` |
| Rail: legs | `metadata`, checked by `RailMetadata` |
| Navan fee: trip fee or agent call fee | `metadata`, checked by `NavanFeeMetadata` |
| Invoices | `invoice`, `invoice_line`, `invoice_line_tax`, `invoice_line_fee` |

- **Tax:** a government charge, such as VAT. It can have a rate.
- **Fee:** a carrier or merchant charge, such as a booking fee. It has no rate.
- **Navan fee:** a separate transaction of type `navan_fee`, not a fee line.
- **Why JSON:** each type has different fields, and we never search by them. Invalid metadata is rejected with 400.
- **Money:** stored as exact decimals and never rounded.

## 2. Duplicate transactions

**Problem:** two POSTs with the same `external_id` arrive at the same time.

**Solution:** `external_id` is UNIQUE in the database, so only one can be saved.

- The first request gets 201.
- The second saves nothing and gets 409 with the existing transaction's `id`.

## 3. Invoice snapshot

**Problem:** changing a transaction later must not change an invoice that includes it.

**Solution:** the invoice stores its own copy of each transaction: type, total, taxes, fees and metadata. Reading an
invoice uses only this copy.

- **Invoiced transactions are locked down.** PATCH and DELETE return 409.
- **Editing and invoicing at the same time is safe.** Both lock the transaction row first, so one waits for the other.
- **The same set of transactions cannot be invoiced twice.** The second request gets 409 with the existing invoice's
  `id`.
- **One transaction can be on two invoices** if the sets differ, such as a flight alone and the whole trip.

## 4. High volume

**What fails first:** many requests changing the same transaction. They wait for each other, and each one holds a
database connection. There are only 10 connections, so other requests may have to wait too.

**What we did:**

- **Short waits:** a request waits up to 5 seconds for a locked row, then gets 503 and can retry.
- **Short database transactions:** they make no calls to other services.
- **Small pages:** lists return 50 rows by default and 100 at most.
- **Fast paging:** each page continues from the last row seen (a cursor), so later pages stay fast.
- **Indexes:** every common lookup has one.

| Lookup | Index |
|---|---|
| By id | Primary key |
| By `external_id` | `uq_transactions_external_id` |
| Is this transaction on an invoice? | `ix_invoice_line_transaction` |
| Is this set already invoiced? | `uq_invoice_transaction_set` |
| List pages | `ix_transactions_page`, `ix_invoice_page` |
