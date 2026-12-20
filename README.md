# Travel transactions and invoices

HTTP API that stores flight, hotel, rail and Navan fee transactions and bills them on frozen invoices.
Java 21, Spring Boot 3.5, file-backed H2. Design notes are in [ARCHITECTURE.md](ARCHITECTURE.md).

## Run

Needs JDK 21 or newer. Nothing else to install.

```bash
./mvnw spring-boot:run
```

The API listens on `http://localhost:8080` (override with `PORT`). Data is kept in `./data/` and survives
restarts; delete that folder to start clean. `DB_URL`, `DB_USER` and `DB_PASSWORD` point it elsewhere.

### Browse the database

The H2 console is off by default. To run with it on:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments=--spring.h2.console.enabled=true
```

Open `http://localhost:8080/h2-console` and log in with:

| Field | Value |
|---|---|
| JDBC URL | `jdbc:h2:file:./data/travel` (replace the default `jdbc:h2:~/test`) |
| User Name | `sa` |
| Password | leave empty |

Local use only: the console allows any SQL, including edits that bypass the API's rules.

## Test

```bash
./mvnw test
```

Tests call the real HTTP API against a file-backed database of their own in
`target/test-db`, so they never touch `./data`. The brief's ten cases:

| # | Case | Test |
|---|---|---|
| 1 | Create each type, GET returns its structure | `TransactionApiTest.createdSeedRoundTripsThroughGet`, `getReturnsTypeSpecificStructure` |
| 2 | Duplicate `external_id` | `TransactionApiTest.duplicateExternalIdReturns409WithExistingId` |
| 3 | Trip invoice, 685.70 EUR | `InvoiceApiTest.tripInvoiceMatchesExpectedFixture` |
| 4 | Snapshot is frozen | `InvoiceApiTest.snapshotIgnoresLaterChangesToTheStoredTransaction` |
| 5 | Mixed currency | `InvoiceApiTest.mixedCurrencyIs409` |
| 6 | Concurrent duplicate create | `ConcurrencyTest.overlappingCreatesWithSameExternalIdStoreOneRow`, `uniqueConstraintCatchesDuplicateThePreCheckCannotSee` |
| 7 | PATCH an invoiced transaction | `InvoiceApiTest.patchingInvoicedTransactionIs409AndSnapshotIsUnchanged` |
| 8 | DELETE an invoiced transaction | `InvoiceApiTest.deletingInvoicedTransactionIs409AndRowRemains` |
| 9 | DELETE invoice keeps transactions | `InvoiceApiTest.deletingInvoiceKeepsAndUnlocksTransactions` |
| 10 | Bounded list | `TransactionApiTest.listDefaultsTo50AndRejectsOversizedLimit` |

## Examples

One full curl per endpoint. Run them in order, from any folder, against an empty database. Only the `VAR=$(...)`
lines need `jq`: they save the new `id` for later calls.

```bash
API=http://localhost:8080
```

| Method and path | Success | Errors |
|---|---|---|
| [`POST /transactions`](#create-transactions) | 201 | 400, 409 duplicate, 413 |
| [`GET /transactions/{id}`](#get-a-transaction) | 200 | 404 |
| [`GET /transactions`](#list-transactions) | 200 | 400 |
| [`PATCH /transactions/{id}`](#patch-a-transaction) | 200 | 400, 404, 409 invoiced |
| [`DELETE /transactions/{id}`](#delete-a-transaction) | 204 | 404, 409 invoiced |
| [`POST /invoices`](#create-an-invoice) | 201 | 400, 404, 409 mixed currency, repeated id or set already invoiced |
| [`GET /invoices/{id}`](#get-an-invoice) | 200 | 404 |
| [`GET /invoices`](#list-invoices) | 200 | 400 |
| [`PATCH /invoices/{id}`](#patch-an-invoice) | 200 | 400, 404, 409 mixed currency, repeated id or set already invoiced |
| [`DELETE /invoices/{id}`](#delete-an-invoice) | 204 | 404 |
| [`GET /health`](#health) | 200 | 503 |

### Create transactions

Flight:

```bash
FLIGHT=$(curl -s -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "flight",
  "external_id": "flight-TXL-LHR-2026-03-11",
  "currency": "EUR",
  "occurred_at": "2026-03-11T06:40:00Z",
  "total": 220.00,
  "tax_lines": [{ "name": "Airport tax", "amount": 15.00 }],
  "fee_lines": [{ "name": "YQ", "amount": 25.00 }],
  "metadata": {
    "origin": "TXL",
    "destination": "LHR",
    "fare": 180.00,
    "coupons": [{
      "carrier": "BA", "flight_number": "BA982", "from": "TXL", "to": "LHR",
      "departure": "2026-03-11T07:00:00Z", "arrival": "2026-03-11T08:20:00Z"
    }]
  }
}' | jq -r .id)
```

Hotel:

```bash
HOTEL=$(curl -s -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "hotel",
  "external_id": "hotel-LON-2026-03-11",
  "currency": "EUR",
  "occurred_at": "2026-03-11T15:00:00Z",
  "total": 331.70,
  "tax_lines": [{ "name": "VAT", "rate": 0.07, "amount": 21.70 }],
  "fee_lines": [],
  "metadata": {
    "name": "Hotel Mitte London",
    "address": { "street": "12 Kingsway", "city": "London", "country": "GB" },
    "check_in": "2026-03-11",
    "check_out": "2026-03-13",
    "nights": 2,
    "room_rate_per_night": 140.00,
    "extras": [{ "name": "Breakfast", "amount": 30.00 }]
  }
}' | jq -r .id)
```

Rail, with a change of train:

```bash
RAIL=$(curl -s -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "rail",
  "external_id": "rail-STP-PAR-2026-03-13",
  "currency": "EUR",
  "occurred_at": "2026-03-13T09:00:00Z",
  "total": 94.00,
  "tax_lines": [],
  "fee_lines": [{ "name": "Booking fee", "amount": 4.00 }],
  "metadata": {
    "legs": [
      { "origin": "London St Pancras", "destination": "Lille Europe",
        "departure": "2026-03-13T09:00:00Z", "arrival": "2026-03-13T10:30:00Z",
        "train_number": "EST9108", "class": "standard" },
      { "origin": "Lille Europe", "destination": "Paris Nord",
        "departure": "2026-03-13T11:00:00Z", "arrival": "2026-03-13T12:05:00Z",
        "train_number": "EST9122", "class": "standard" }
    ]
  }
}' | jq -r .id)
```

Navan trip fee:

```bash
TRIP_FEE=$(curl -s -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "navan_fee",
  "external_id": "navan-trip-fee-2026-03-11",
  "currency": "EUR",
  "occurred_at": "2026-03-11T06:40:00Z",
  "total": 25.00,
  "tax_lines": [],
  "fee_lines": [],
  "metadata": {
    "fee_kind": "trip_fee",
    "description": "Navan trip fee",
    "related_external_id": "flight-TXL-LHR-2026-03-11"
  }
}' | jq -r .id)
```

Navan agent call fee:

```bash
AGENT_FEE=$(curl -s -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "navan_fee",
  "external_id": "navan-agent-call-2026-03-11",
  "currency": "EUR",
  "occurred_at": "2026-03-11T18:00:00Z",
  "total": 15.00,
  "tax_lines": [],
  "fee_lines": [],
  "metadata": {
    "fee_kind": "agent_call_fee",
    "description": "Agent fee for support call",
    "related_external_id": "hotel-LON-2026-03-11"
  }
}' | jq -r .id)
```

**Duplicate `external_id`:** post the trip fee again. The answer is 409 with the existing `id`, and the list still holds
exactly one such row.

```bash
curl -i -X POST $API/transactions -H 'Content-Type: application/json' -d '{
  "type": "navan_fee",
  "external_id": "navan-trip-fee-2026-03-11",
  "currency": "EUR",
  "occurred_at": "2026-03-11T06:40:00Z",
  "total": 25.00,
  "tax_lines": [],
  "fee_lines": [],
  "metadata": { "fee_kind": "trip_fee" }
}'

curl -s $API/transactions | jq '[.items[] | select(.external_id == "navan-trip-fee-2026-03-11")] | length'
```

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "a transaction with external_id 'navan-trip-fee-2026-03-11' already exists",
  "instance": "/transactions",
  "id": "txn_..."
}
```

### Get a transaction

```bash
curl -i $API/transactions/$FLIGHT
```

### List transactions

Newest first. `limit` defaults to 50 and may not exceed 100. Pass `next_cursor` back to get the next page; it is
`null` on the last one.

```bash
curl -i "$API/transactions"
curl -i "$API/transactions?limit=2"

NEXT=$(curl -s "$API/transactions?limit=2" | jq -r .next_cursor)
curl -i "$API/transactions?limit=2&cursor=$NEXT"

curl -i "$API/transactions?limit=1000"   # 400
```

### Patch a transaction

Send only what changes. Lists and `metadata` are replaced whole.

```bash
curl -i -X PATCH $API/transactions/$RAIL -H 'Content-Type: application/json' -d '{
  "total": 94.00,
  "occurred_at": "2026-03-13T09:00:00Z",
  "fee_lines": [{ "name": "Booking fee", "amount": 4.00 }]
}'
```

### Create an invoice

For a whole trip:

```bash
INVOICE=$(curl -s -X POST $API/invoices -H 'Content-Type: application/json' -d '{
  "transaction_ids": ["'$FLIGHT'", "'$HOTEL'", "'$RAIL'", "'$TRIP_FEE'", "'$AGENT_FEE'"]
}' | jq -r .id)
```

For one transaction. The flight is also on the trip invoice, which is allowed because the set is different:

```bash
SINGLE=$(curl -s -X POST $API/invoices -H 'Content-Type: application/json' -d '{
  "transaction_id": "'$FLIGHT'"
}' | jq -r .id)
```

**The same set again**, in any order, returns 409 with the existing invoice's `id`:

```bash
curl -i -X POST $API/invoices -H 'Content-Type: application/json' -d '{
  "transaction_ids": ["'$AGENT_FEE'", "'$TRIP_FEE'", "'$RAIL'", "'$HOTEL'", "'$FLIGHT'"]
}'
```

### Get an invoice

```bash
curl -i $API/invoices/$INVOICE
```

The response, with `lines` left out:

```json
{
  "id": "inv_...",
  "currency": "EUR",
  "tax_rollup": [
    { "name": "Airport tax", "amount": 15.00 },
    { "name": "VAT", "rate": 0.07, "amount": 21.70 }
  ],
  "fee_rollup": [
    { "name": "YQ", "amount": 25.00 },
    { "name": "Booking fee", "amount": 4.00 }
  ],
  "totals": {
    "flight": 220.00,
    "hotel": 331.70,
    "rail": 94.00,
    "trip_fee": 25.00,
    "agent_call_fee": 15.00,
    "grand_total": 685.70
  }
}
```

### List invoices

Headers only, with the same paging rules as transactions.

```bash
curl -i "$API/invoices?limit=10"
```

### Patch an invoice

Replaces the set of transactions and rebuilds the snapshot. This drops the agent call fee:

```bash
curl -i -X PATCH $API/invoices/$INVOICE -H 'Content-Type: application/json' -d '{
  "transaction_ids": ["'$FLIGHT'", "'$HOTEL'", "'$RAIL'", "'$TRIP_FEE'"]
}'
```

### Delete a transaction

While a transaction is on an invoice, PATCH and DELETE both return 409 and change nothing:

```bash
curl -i -X PATCH $API/transactions/$FLIGHT -H 'Content-Type: application/json' -d '{ "total": 1.00 }'
curl -i -X DELETE $API/transactions/$FLIGHT
```

### Delete an invoice

Its transactions remain, and can then be changed or deleted again:

```bash
curl -i -X DELETE $API/invoices/$SINGLE      # 204
curl -i -X DELETE $API/invoices/$INVOICE     # 204
curl -i $API/transactions/$FLIGHT            # 200, still there
curl -i -X DELETE $API/transactions/$FLIGHT  # 204
```

### Health

```bash
curl -i $API/health
```

## Behaviour where the brief left a choice

| Topic | Choice |
|---|---|
| Duplicate `external_id` | 409 with the existing `id`, whether or not the bodies match |
| Order of checks on create | Shared fields, then duplicate, then `metadata`. So `duplicate_flight`, which has no coupons, is a 409 and not a 400 |
| PATCH transaction | Omitted or null fields are unchanged. Lists and `metadata` are replaced whole. `type`, `external_id` and `currency` cannot change (400) |
| Same id twice on one invoice | 409 |
| Same transaction on two invoices | Allowed if the sets differ. The exact same set, in any order, is a 409 with the existing `id` |
| Rollups | Tax by name and rate (no rate is its own group), fees by name |
| `limit` above 100 | 400, not silently capped |
| Amounts | At most the currency's own decimals (EUR 2, JPY 0); more is a 400, never rounded. Negative amounts are rejected |
| `total` against its parts | Not checked: rail has no fare field, so the parts need not add up |
| Types inside `metadata` | Strict, because it is stored as sent: `"nights": "2"` is a 400. Its amounts follow the currency's decimals too |
| Size limits | `metadata` over 64 KB is a 400; a body over 512 KB is a 413 |
| Contended row | Waits up to 5 s, then 503 with `Retry-After` and nothing written |

Errors are RFC 7807 problem documents. `GET /health` reports status.
