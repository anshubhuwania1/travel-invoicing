package com.navan.travel;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class TransactionApiTest extends ApiTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"flight", "hotel", "rail", "trip_fee", "agent_call_fee"})
    void createdSeedRoundTripsThroughGet(String name) {
        ObjectNode seed = seed(name);

        JsonNode stored = get("/transactions/" + create(seed)).body();

        assertThat(stored.get("type")).isEqualTo(seed.get("type"));
        assertThat(stored.get("external_id")).isEqualTo(seed.get("external_id"));
        assertThat(stored.get("currency")).isEqualTo(seed.get("currency"));
        assertThat(stored.get("occurred_at")).isEqualTo(seed.get("occurred_at"));
        assertMoney(stored.get("total"), seed.get("total").asText());
        assertThat(stored.get("metadata")).isEqualTo(seed.get("metadata"));
        assertThat(stored.get("tax_lines")).hasSameSizeAs(seed.get("tax_lines"));
        assertThat(stored.get("fee_lines")).hasSameSizeAs(seed.get("fee_lines"));
    }

    @Test
    void getReturnsTypeSpecificStructure() {
        JsonNode flight = get("/transactions/" + createSeed("flight")).body();
        JsonNode hotel = get("/transactions/" + createSeed("hotel")).body();
        JsonNode rail = get("/transactions/" + createSeed("rail")).body();
        JsonNode tripFee = get("/transactions/" + createSeed("trip_fee")).body();
        JsonNode agentFee = get("/transactions/" + createSeed("agent_call_fee")).body();

        assertThat(flight.at("/metadata/coupons/0/flight_number").asText()).isEqualTo("BA982");
        assertThat(flight.at("/metadata/origin").asText()).isEqualTo("TXL");
        assertThat(flight.at("/tax_lines/0/name").asText()).isEqualTo("Airport tax");
        assertThat(flight.at("/fee_lines/0/name").asText()).isEqualTo("YQ");
        assertThat(hotel.at("/metadata/name").asText()).isEqualTo("Hotel Mitte London");
        assertThat(hotel.at("/metadata/address/street").asText()).isEqualTo("12 Kingsway");
        assertMoney(hotel.at("/tax_lines/0/rate"), "0.07");
        assertThat(rail.at("/metadata/legs")).hasSize(2);
        assertThat(rail.at("/metadata/legs/1/train_number").asText()).isEqualTo("EST9122");
        assertThat(tripFee.at("/metadata/fee_kind").asText()).isEqualTo("trip_fee");
        assertThat(agentFee.at("/metadata/fee_kind").asText()).isEqualTo("agent_call_fee");
    }

    @Test
    void extraMetadataFieldsAndExactDecimalsSurvive() {
        ObjectNode flight = seed("flight");
        ((ObjectNode) flight.get("metadata")).put("cabin", "economy")
                .put("fare", new java.math.BigDecimal("12345678901234567.89"));

        JsonNode metadata = get("/transactions/" + create(flight)).body().get("metadata");

        assertThat(metadata.get("cabin").asText()).isEqualTo("economy");
        assertMoney(metadata.get("fare"), "12345678901234567.89");
    }

    @Test
    void amountsAndRatesUseTheirNaturalDecimals() {
        ObjectNode fee = seed("trip_fee").put("currency", "JPY").put("total", 1500);
        fee.putArray("tax_lines").addObject().put("name", "Duty").put("rate", 10).put("amount", 100);

        JsonNode stored = get("/transactions/" + create(fee)).body();

        assertThat(stored.get("total").toString()).isEqualTo("1500");
        assertThat(stored.at("/tax_lines/0/rate").toString()).isEqualTo("10");
        JsonNode flight = get("/transactions/" + createSeed("flight")).body();
        assertThat(flight.get("total").decimalValue().toPlainString()).isEqualTo("220.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"flight", "duplicate_flight"})
    void duplicateExternalIdReturns409WithExistingId(String second) {
        String id = createSeed("flight");

        Response duplicate = post("/transactions", seed(second));

        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(duplicate.id()).isEqualTo(id);
        assertThat(count("transactions")).isEqualTo(1);
        assertThat(count("transaction_tax_line")).isEqualTo(1);
    }

    @Test
    void unknownIdIs404() {
        assertThat(get("/transactions/nope").status()).isEqualTo(404);
        assertThat(patch("/transactions/nope", json("{\"total\": 1}")).status()).isEqualTo(404);
        assertThat(delete("/transactions/nope").status()).isEqualTo(404);
    }

    @ParameterizedTest(name = "{0}: {1} = {2}")
    @CsvSource(delimiter = '|', value = {
        "flight   | type                 | \"cruise\"",
        "flight   | type                 | 0",
        "flight   | type                 | \"hotel\"",
        "flight   | external_id          | \" \"",
        "flight   | currency             | \"ZZZ\"",
        "flight   | currency             | null",
        "flight   | currency             | \"\"",
        "flight   | currency             | \"eur\"",
        "flight   | currency             | \"XXX\"",
        "flight   | occurred_at          | \"yesterday\"",
        "flight   | occurred_at          | 5",
        "flight   | total                | null",
        "flight   | total                | -1",
        "flight   | total                | 1.001",
        "flight   | tax_lines            | null",
        "flight   | tax_lines            | [null]",
        "flight   | tax_lines            | [{\"name\":\"VAT\"}]",
        "flight   | fee_lines            | null",
        "flight   | metadata             | null",
        "flight   | metadata             | {}",
        "flight   | metadata             | []",
        "flight   | metadata/coupons     | []",
        "flight   | metadata/coupons     | [{\"from\":\"TXL\"}]",
        "hotel    | metadata/address     | null",
        "hotel    | metadata/address     | {\"city\":\"London\"}",
        "hotel    | metadata/check_out   | \"2026-03-01\"",
        "flight   | metadata/fare        | 1e20000",
        "flight   | metadata/fare        | 180.001",
        "flight   | metadata/fare        | \"180\"",
        "flight   | metadata/extra       | {\"deep\":[1e-20000]}",
        "flight   | metadata/coupons     | [{\"flight_number\":\"1\",\"from\":\"A\",\"to\":\"B\",\"departure\":5,\"arrival\":6}]",
        "hotel    | metadata/nights      | \"2\"",
        "hotel    | metadata/nights      | 2.5",
        "hotel    | metadata/name        | 123",
        "hotel    | metadata/extras      | [{\"name\":\"Breakfast\",\"amount\":1.005}]",
        "hotel    | metadata/room_rate_per_night | 1.005",
        "rail     | metadata/legs        | []",
        "trip_fee | metadata/fee_kind    | \"surprise_fee\"",
        "trip_fee | metadata/fee_kind    | null"
    })
    void invalidPayloadIs400AndStoresNothing(String name, String path, String value) throws Exception {
        ObjectNode body = seed(name);
        String[] parts = path.split("/");
        ObjectNode parent = parts.length == 1 ? body : (ObjectNode) body.get(parts[0]);
        parent.set(parts[parts.length - 1], JSON.readTree(value));

        Response response = post("/transactions", body);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(400);
        assertThat(response.body().get("detail").asText()).isNotBlank();
        assertThat(count("transactions")).isZero();
    }

    @ParameterizedTest(name = "{0} {1} = {2}")
    @CsvSource(delimiter = '|', value = {
        "flight | external_id      | \"\"            | external_id: must not be blank",
        "flight | tax_lines        | [{\"name\":\"x\"}] | tax_lines[0].amount: must not be null",
        "flight | tax_lines        | [null]          | tax_lines[0]: must not be null",
        "flight | tax_lines        | [{\"name\":\"x\",\"amount\":\"y\"}] | invalid value for tax_lines[0].amount",
        "flight | occurred_at      | 5               | invalid value for occurred_at",
        "flight | currency         | \"XXX\"         | currency must be a real currency such as EUR",
        "flight | metadata/coupons | []              | metadata.coupons: must not be empty",
        "hotel  | metadata/check_in  | null          | metadata.check_in: must not be null",
        "hotel  | metadata/check_out | \"2026-03-01\" | check_out must not be before check_in"
    })
    void validationMessagesUseTheNamesClientsSend(String name, String path, String value, String message)
            throws Exception {
        ObjectNode body = seed(name);
        String[] parts = path.split("/");
        ObjectNode parent = parts.length == 1 ? body : (ObjectNode) body.get(parts[0]);
        parent.set(parts[parts.length - 1], JSON.readTree(value));

        assertThat(post("/transactions", body).body().get("detail").asText()).isEqualTo(message);
    }

    @Test
    void limitErrorNamesTheParameterAndItsBound() {
        assertThat(get("/transactions?limit=1000").body().get("detail").asText())
                .isEqualTo("limit: must be less than or equal to 100");
    }

    @Test
    void oversizedMetadataIs400AndOversizedBodyIs413() {
        ObjectNode body = seed("flight");
        ObjectNode metadata = (ObjectNode) body.get("metadata");

        metadata.put("note", "x".repeat(60_000));
        assertThat(post("/transactions", body).status()).isEqualTo(201);

        body.put("external_id", "other");
        metadata.put("note", "x".repeat(70_000));
        assertThat(post("/transactions", body).status()).isEqualTo(400);

        metadata.put("note", "x".repeat(2_000_000));
        assertThat(post("/transactions", body).status()).isEqualTo(413);
        assertThat(count("transactions")).isEqualTo(1);
    }

    @Test
    void malformedJsonIs400() {
        assertThat(send("POST", "/transactions", "{not json").status()).isEqualTo(400);
    }

    @Test
    void patchReplacesSuppliedFieldsAndKeepsTheRest() {
        String id = createSeed("flight");

        Response patched = patch("/transactions/" + id, json("""
                {"total": 240.5, "tax_lines": [{"name": "VAT", "rate": 0.2, "amount": 20},
                                               {"name": "Airport tax", "amount": 15.5}]}"""));

        assertThat(patched.status()).isEqualTo(200);
        JsonNode stored = get("/transactions/" + id).body();
        assertThat(stored).isEqualTo(patched.body());
        assertMoney(stored.get("total"), "240.50");
        assertThat(stored.get("tax_lines")).hasSize(2);
        assertThat(stored.at("/fee_lines/0/name").asText()).isEqualTo("YQ");
        assertThat(stored.at("/metadata/coupons")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"external_id\": \"other\"}",
        "{\"currency\": \"USD\", \"total\": 1}",
        "{\"type\": \"hotel\", \"total\": 1}",
        "{\"total\": 1.234}",
        "{\"occurred_at\": 5}",
        "{\"metadata\": {}}",
        "{\"metadata\": null}",
        "{\"metadata\": {\"origin\":\"A\",\"destination\":\"B\",\"fare\":1.005,\"coupons\":[{\"flight_number\":\"1\","
                + "\"from\":\"A\",\"to\":\"B\",\"departure\":\"2026-03-11T07:00:00Z\",\"arrival\":\"2026-03-11T08:00:00Z\"}]}}"
    })
    void invalidPatchIs400AndChangesNothing(String body) {
        String id = createSeed("flight");
        JsonNode before = get("/transactions/" + id).body();

        assertThat(patch("/transactions/" + id, json(body)).status()).isEqualTo(400);

        assertThat(get("/transactions/" + id).body()).isEqualTo(before);
    }

    @Test
    void deleteRemovesTransactionAndItsLines() {
        String id = createSeed("flight");

        assertThat(delete("/transactions/" + id).status()).isEqualTo(204);

        assertThat(get("/transactions/" + id).status()).isEqualTo(404);
        assertThat(count("transaction_tax_line") + count("transaction_fee_line")).isZero();
    }

    @Test
    void listDefaultsTo50AndRejectsOversizedLimit() {
        createFees(55);

        JsonNode page = get("/transactions").body();

        assertThat(page.get("items")).hasSize(50);
        assertThat(page.get("next_cursor").isTextual()).isTrue();
        assertThat(get("/transactions?limit=1000").status()).isEqualTo(400);
        assertThat(get("/transactions?limit=0").status()).isEqualTo(400);
        assertThat(get("/transactions?limit=abc").status()).isEqualTo(400);
        assertThat(get("/transactions?cursor=garbage").status()).isEqualTo(400);
    }

    @Test
    void cursorPagingVisitsEveryRowOnceEvenWhenTimestampsTie() {
        List<String> created = createFees(11);
        jdbc.update("UPDATE transactions SET created_at = TIMESTAMP WITH TIME ZONE '2026-01-01 00:00:00.123456+00'");

        List<String> seen = new ArrayList<>();
        String path = "/transactions?limit=4";
        while (path != null) {
            JsonNode page = get(path).body();
            page.get("items").forEach(item -> seen.add(item.get("id").asText()));
            path = page.path("next_cursor").isTextual()
                    ? "/transactions?limit=4&cursor=" + page.get("next_cursor").asText()
                    : null;
        }

        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(created);
    }

    @Test
    void healthIsUp() {
        assertThat(get("/health").body().get("status").asText()).isEqualTo("UP");
    }

    private List<String> createFees(int n) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            ids.add(create(seed("trip_fee").put("external_id", "fee-" + i)));
        }
        return ids;
    }
}
