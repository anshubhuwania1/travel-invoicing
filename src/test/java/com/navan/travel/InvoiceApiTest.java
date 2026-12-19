package com.navan.travel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;

class InvoiceApiTest extends ApiTestBase {

    private String[] createTrip() {
        return Stream.of("flight", "hotel", "rail", "trip_fee", "agent_call_fee")
                .map(this::createSeed).toArray(String[]::new);
    }

    @Test
    void tripInvoiceMatchesExpectedFixture() {
        JsonNode expected = fixture("expected-invoice.json");

        Response created = invoice(createTrip());
        assertThat(created.status()).isEqualTo(201);
        JsonNode invoice = get("/invoices/" + created.id()).body();

        assertThat(invoice).isEqualTo(created.body());
        assertThat(invoice.get("currency")).isEqualTo(expected.get("currency"));
        assertThat(invoice.get("lines")).hasSize(expected.get("line_count_minimum").asInt());
        assertThat(invoice.get("totals")).hasSameSizeAs(expected.get("totals"));
        expected.get("totals").fields().forEachRemaining(
                e -> assertMoney(invoice.get("totals").get(e.getKey()), e.getValue().asText()));
        assertMoney(invoice.at("/totals/grand_total"), "685.70");
        assertRollup(invoice.get("tax_rollup"), expected.get("tax_rollup_example"));
        assertRollup(invoice.get("fee_rollup"), expected.get("fee_rollup_example"));
        assertThat(invoice.at("/lines/0/metadata/coupons/0/flight_number").asText()).isEqualTo("BA982");
        assertThat(invoice.at("/lines/1/metadata/address/city").asText()).isEqualTo("London");
        assertThat(invoice.at("/lines/2/metadata/legs")).hasSize(2);
        assertThat(invoice.at("/lines/3/metadata/fee_kind").asText()).isEqualTo("trip_fee");
        assertThat(invoice.at("/lines/4/metadata/fee_kind").asText()).isEqualTo("agent_call_fee");
    }

    private static void assertRollup(JsonNode actual, JsonNode expected) {
        assertThat(actual).hasSameSizeAs(expected);
        for (int i = 0; i < expected.size(); i++) {
            assertThat(actual.get(i).get("name")).isEqualTo(expected.get(i).get("name"));
            assertMoney(actual.get(i).get("amount"), expected.get(i).get("amount").asText());
            assertThat(actual.get(i).has("rate")).isEqualTo(expected.get(i).has("rate"));
            if (expected.get(i).has("rate")) {
                assertMoney(actual.get(i).get("rate"), expected.get(i).get("rate").asText());
            }
        }
    }

    @Test
    void rollupMergesSameNameAndRateButKeepsDifferentRatesApart() {
        String a = create(withTaxes("a", "[{\"name\":\"VAT\",\"rate\":0.07,\"amount\":0.1}]"));
        String b = create(withTaxes("b", "[{\"name\":\"VAT\",\"rate\":0.070,\"amount\":0.2}]"));
        String c = create(withTaxes("c", "[{\"name\":\"VAT\",\"rate\":0.19,\"amount\":1},{\"name\":\"VAT\",\"amount\":2}]"));

        JsonNode rollup = invoice(a, b, c).body().get("tax_rollup");

        assertThat(rollup).hasSize(3);
        assertMoney(rollup.at("/0/amount"), "0.30");
        assertMoney(rollup.at("/1/amount"), "1.00");
        assertMoney(rollup.at("/2/amount"), "2.00");
    }

    private static ObjectNode withTaxes(String externalId, String taxes) {
        try {
            return seed("hotel").put("external_id", externalId).set("tax_lines", JSON.readTree(taxes));
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void singleTransactionIdIsAccepted() {
        String flight = createSeed("flight");

        Response created = post("/invoices", json("{\"transaction_id\": \"" + flight + "\"}"));

        assertThat(created.status()).isEqualTo(201);
        assertMoney(created.body().at("/totals/grand_total"), "220");
    }

    @Test
    void snapshotIgnoresLaterChangesToTheStoredTransaction() {
        String flight = createSeed("flight");
        String invoice = invoice(flight).id();

        // PATCH is refused once billed, so mutate the row underneath the API.
        jdbc.update("UPDATE transactions SET total = 999, metadata = JSON '{}' WHERE id = ?", flight);
        jdbc.update("UPDATE transaction_tax_line SET amount = 999 WHERE transaction_id = ?", flight);

        JsonNode after = get("/invoices/" + invoice).body();
        assertMoney(get("/transactions/" + flight).body().get("total"), "999");
        assertMoney(after.at("/lines/0/total"), "220.00");
        assertMoney(after.at("/totals/flight"), "220.00");
        assertMoney(after.at("/totals/grand_total"), "220.00");
        assertMoney(after.at("/tax_rollup/0/amount"), "15.00");
        assertThat(after.at("/lines/0/metadata/coupons")).hasSize(1);
    }

    @Test
    void mixedCurrencyIs409() {
        String eur = createSeed("flight");
        String usd = create(seed("hotel").put("currency", "USD"));

        assertThat(invoice(eur, usd).status()).isEqualTo(409);
        assertThat(count("invoice")).isZero();
    }

    @Test
    void repeatedIdIs409AndMissingIdIs404() {
        String flight = createSeed("flight");

        assertThat(invoice(flight, flight).status()).isEqualTo(409);
        assertThat(invoice(flight, "nope").status()).isEqualTo(404);
        assertThat(count("invoice")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"transaction_ids\": []}", "{\"transaction_ids\": [null]}",
        "{\"transaction_id\": \" \"}", "{\"transaction_id\": \"a\", \"transaction_ids\": [\"b\"]}"})
    void invalidInvoiceBodyIs400(String body) {
        assertThat(post("/invoices", json(body)).status()).isEqualTo(400);
    }

    @Test
    void invalidInvoiceMessagesUseTheNamesClientsSend() {
        assertThat(post("/invoices", json("{}")).body().get("detail").asText())
                .isEqualTo("provide exactly one of transaction_id or transaction_ids");
        assertThat(post("/invoices", json("{\"transaction_ids\": [\"\"]}")).body().get("detail").asText())
                .isEqualTo("transaction_ids[0]: must not be blank");
    }

    @Test
    void patchingInvoicedTransactionIs409AndSnapshotIsUnchanged() {
        String flight = createSeed("flight");
        String invoice = invoice(flight).id();
        JsonNode before = get("/invoices/" + invoice).body();

        assertThat(patch("/transactions/" + flight, json("{\"total\": 1}")).status()).isEqualTo(409);

        assertMoney(get("/transactions/" + flight).body().get("total"), "220");
        assertThat(get("/invoices/" + invoice).body()).isEqualTo(before);
    }

    @Test
    void deletingInvoicedTransactionIs409AndRowRemains() {
        String flight = createSeed("flight");
        invoice(flight);

        assertThat(delete("/transactions/" + flight).status()).isEqualTo(409);

        assertThat(get("/transactions/" + flight).status()).isEqualTo(200);
    }

    @Test
    void deletingInvoiceKeepsAndUnlocksTransactions() {
        String flight = createSeed("flight");
        String invoice = invoice(flight).id();

        assertThat(delete("/invoices/" + invoice).status()).isEqualTo(204);

        assertThat(get("/invoices/" + invoice).status()).isEqualTo(404);
        assertThat(count("invoice_line") + count("invoice_line_tax") + count("invoice_line_fee")).isZero();
        assertThat(get("/transactions/" + flight).status()).isEqualTo(200);
        assertThat(patch("/transactions/" + flight, json("{\"total\": 230}")).status()).isEqualTo(200);
    }

    @Test
    void patchInvoiceRebuildsSnapshotFromCurrentTransactions() {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String rail = createSeed("rail");
        String invoice = invoice(flight, rail).id();
        jdbc.update("UPDATE transactions SET total = 230 WHERE id = ?", flight);

        Response patched = patch("/invoices/" + invoice, idsBody(flight, hotel));

        assertThat(patched.status()).isEqualTo(200);
        assertThat(patched.id()).isEqualTo(invoice);
        assertThat(get("/invoices/" + invoice).body()).isEqualTo(patched.body());
        assertMoney(patched.body().at("/totals/grand_total"), "561.70");
        assertThat(count("invoice_line")).isEqualTo(2);
        assertThat(patch("/transactions/" + rail, json("{\"total\": 95}")).status()).isEqualTo(200);
    }

    @Test
    void failedInvoicePatchLeavesItUnchanged() {
        String flight = createSeed("flight");
        String usd = create(seed("hotel").put("currency", "USD"));
        String invoice = invoice(flight).id();
        JsonNode before = get("/invoices/" + invoice).body();

        assertThat(patch("/invoices/" + invoice, idsBody(flight, usd)).status()).isEqualTo(409);
        assertThat(patch("/invoices/" + invoice, idsBody(flight, "nope")).status()).isEqualTo(404);
        assertThat(patch("/invoices/nope", idsBody(flight)).status()).isEqualTo(404);
        assertThat(delete("/invoices/nope").status()).isEqualTo(404);

        assertThat(get("/invoices/" + invoice).body()).isEqualTo(before);
    }

    @Test
    void transactionsCanBeSharedAsLongAsTheSetDiffers() {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String rail = createSeed("rail");

        assertThat(invoice(flight).status()).isEqualTo(201);
        assertThat(invoice(flight, hotel).status()).isEqualTo(201);
        assertThat(invoice(flight, hotel, rail).status()).isEqualTo(201);
        assertThat(count("invoice")).isEqualTo(3);
    }

    @Test
    void sameSetInAnyOrderIs409WithTheExistingInvoiceId() {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String trip = invoice(flight, hotel).id();
        String single = invoice(flight).id();

        Response sameTrip = invoice(hotel, flight);
        Response sameSingle = post("/invoices", json("{\"transaction_id\": \"" + flight + "\"}"));

        assertThat(sameTrip.status()).isEqualTo(409);
        assertThat(sameTrip.id()).isEqualTo(trip);
        assertThat(sameSingle.status()).isEqualTo(409);
        assertThat(sameSingle.id()).isEqualTo(single);
        assertThat(count("invoice")).isEqualTo(2);
    }

    @Test
    void patchCannotTakeAnotherInvoicesSetButCanKeepItsOwn() {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String trip = invoice(flight, hotel).id();
        String single = invoice(flight).id();
        JsonNode before = get("/invoices/" + single).body();

        Response taken = patch("/invoices/" + single, idsBody(hotel, flight));

        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.id()).isEqualTo(trip);
        assertThat(get("/invoices/" + single).body()).isEqualTo(before);
        assertThat(patch("/invoices/" + trip, idsBody(hotel, flight)).status()).isEqualTo(200);
    }

    @Test
    void setIsFreeAgainAfterItsInvoiceIsPatchedOrDeleted() {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String first = invoice(flight, hotel).id();

        patch("/invoices/" + first, idsBody(flight));
        assertThat(invoice(flight, hotel).status()).isEqualTo(201);

        delete("/invoices/" + first);
        assertThat(invoice(flight).status()).isEqualTo(201);
    }

    @Test
    void sharedTransactionStaysFrozenUntilItsLastInvoiceIsGone() {
        String flight = createSeed("flight");
        String single = invoice(flight).id();
        String trip = invoice(flight, createSeed("hotel")).id();

        delete("/invoices/" + single);
        assertThat(patch("/transactions/" + flight, json("{\"total\": 1}")).status()).isEqualTo(409);

        delete("/invoices/" + trip);
        assertThat(patch("/transactions/" + flight, json("{\"total\": 1}")).status()).isEqualTo(200);
    }

    @Test
    void databaseItselfRefusesTwoInvoicesForOneSet() {
        invoice(createSeed("flight"));

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO invoice (id, currency, total, created_at, updated_at, transaction_set_hash)
                SELECT 'copy', currency, total, created_at, updated_at, transaction_set_hash FROM invoice"""))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void listIsPaginated() {
        for (String name : new String[] {"hotel", "rail", "flight"}) {
            invoice(createSeed(name));
        }

        JsonNode first = get("/invoices?limit=2").body();
        JsonNode second = get("/invoices?limit=2&cursor=" + first.get("next_cursor").asText()).body();

        assertThat(first.get("items")).hasSize(2);
        assertMoney(first.at("/items/0/grand_total"), "220");
        assertThat(second.get("items")).hasSize(1);
        assertThat(second.path("next_cursor").isTextual()).isFalse();
        assertThat(get("/invoices?limit=1000").status()).isEqualTo(400);
    }
}
