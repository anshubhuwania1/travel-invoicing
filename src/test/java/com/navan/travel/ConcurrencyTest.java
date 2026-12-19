package com.navan.travel;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ConcurrencyTest extends ApiTestBase {

    private final ExecutorService pool = Executors.newFixedThreadPool(16);

    @Autowired
    PlatformTransactionManager transactionManager;

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    @Test
    void overlappingCreatesWithSameExternalIdStoreOneRow() throws Exception {
        List<Response> responses = runTogether(16, i -> post("/transactions", seed("flight")));

        assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.status() == 409).hasSize(15);
        assertThat(responses).extracting(Response::id).containsOnly(responses.getFirst().id());
        assertThat(count("transactions")).isEqualTo(1);
        assertThat(count("transaction_tax_line")).isEqualTo(1);
    }

    /** Forces the window where the pre-check sees nothing, so only the unique constraint can help. */
    @Test
    void uniqueConstraintCatchesDuplicateThePreCheckCannotSee() {
        Response response = whileHolding(
                () -> jdbc.update("""
                        INSERT INTO transactions
                        VALUES ('winner', 'FLIGHT', 'flight-TXL-LHR-2026-03-11', 'EUR', CURRENT_TIMESTAMP, 220,
                                JSON '{}', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"""),
                () -> post("/transactions", seed("flight")));

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.id()).isEqualTo("winner");
        assertThat(count("transactions")).isEqualTo(1);
    }

    @Test
    void invoiceCreationWaitsForInFlightTransactionChangeAndBillsTheNewValue() {
        String flight = createSeed("flight");

        Response response = whileHolding(
                () -> jdbc.update("UPDATE transactions SET total = 300 WHERE id = ?", flight),
                () -> invoice(flight));

        assertThat(response.status()).isEqualTo(201);
        assertMoney(response.body().at("/totals/grand_total"), "300");
    }

    @Test
    void transactionPatchWaitsForInFlightInvoiceAndIsThenRefused() {
        String flight = createSeed("flight");

        Response response = whileHolding(
                () -> {
                    jdbc.queryForList("SELECT id FROM transactions WHERE id = ? FOR UPDATE", flight);
                    jdbc.update("INSERT INTO invoice VALUES ('inv', 'EUR', 220, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'hash')");
                    jdbc.update("""
                            INSERT INTO invoice_line VALUES ('line', 'inv', 0, ?, 'FLIGHT', 'x', 'EUR',
                                                             CURRENT_TIMESTAMP, 220, JSON '{}')""", flight);
                },
                () -> patch("/transactions/" + flight, json("{\"total\": 1}")));

        assertThat(response.status()).isEqualTo(409);
        assertMoney(get("/transactions/" + flight).body().get("total"), "220");
    }

    @Test
    void overlappingPatchesNeverTearLines() throws Exception {
        String flight = createSeed("flight");

        List<Response> responses = runTogether(12, i -> {
            int size = i % 4 + 1;
            List<String> lines = new ArrayList<>();
            for (int n = 0; n < size; n++) {
                lines.add("{\"name\":\"w" + i + "\",\"amount\":" + i + "}");
            }
            String list = "[" + String.join(",", lines) + "]";
            return patch("/transactions/" + flight,
                    json("{\"total\":" + i + ",\"tax_lines\":" + list + ",\"fee_lines\":" + list + "}"));
        });

        assertThat(responses).extracting(Response::status).containsOnly(200);
        JsonNode stored = get("/transactions/" + flight).body();
        int winner = stored.get("total").intValue();
        for (String field : List.of("tax_lines", "fee_lines")) {
            assertThat(stored.get(field)).hasSize(winner % 4 + 1)
                    .allSatisfy(line -> assertThat(line.get("name").asText()).isEqualTo("w" + winner));
        }
    }

    /** Every request lists the same ids in a different order; a 503 here would mean a deadlock. */
    @Test
    void overlappingInvoicesForTheSameSetCreateOneWithoutDeadlock() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            ids.add(create(seed("trip_fee").put("external_id", "fee-" + i)));
        }

        for (int round = 0; round < 5; round++) {
            List<Response> responses = runTogether(12, i -> {
                List<String> shuffled = new ArrayList<>(ids);
                Collections.shuffle(shuffled, new Random(i));
                return invoice(shuffled.toArray(String[]::new));
            });

            assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
            assertThat(responses).filteredOn(r -> r.status() == 409).hasSize(11);
            assertThat(count("invoice_line")).isEqualTo(30);
            delete("/invoices/" + responses.stream().filter(r -> r.status() == 201).findFirst().orElseThrow().id());
        }
    }

    @Test
    void overlappingInvoicesForDifferentSetsSharingTransactionsAllSucceed() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            ids.add(create(seed("trip_fee").put("external_id", "fee-" + i)));
        }

        List<Response> responses = runTogether(12, i -> {
            List<String> allButOne = new ArrayList<>(ids);
            allButOne.remove(i);
            Collections.shuffle(allButOne, new Random(i));
            return invoice(allButOne.toArray(String[]::new));
        });

        assertThat(responses).extracting(Response::status).containsOnly(201);
        assertThat(count("invoice_line")).isEqualTo(12 * 11);
    }

    @Test
    void readsNeverMixTwoVersionsOfATransaction() throws Exception {
        String flight = createSeed("flight");
        patch("/transactions/" + flight, linesOf(0));

        List<JsonNode> reads = readWhileWriting("/transactions/" + flight,
                i -> patch("/transactions/" + flight, linesOf(i)));

        assertThat(reads).allSatisfy(read -> {
            for (String field : List.of("tax_lines", "fee_lines")) {
                assertThat(read.get(field)).hasSize(read.get("total").intValue() % 4 + 1)
                        .allSatisfy(line -> assertThat(line.get("amount")).isEqualTo(read.get("total")));
            }
        });
    }

    @Test
    void readsNeverMixTwoVersionsOfAnInvoice() throws Exception {
        String flight = createSeed("flight");
        String hotel = createSeed("hotel");
        String invoice = invoice(flight).id();

        List<JsonNode> reads = readWhileWriting("/invoices/" + invoice, i -> patch("/invoices/" + invoice,
                i % 2 == 0 ? idsBody(flight) : idsBody(flight, hotel)));

        assertThat(reads).allSatisfy(read ->
                assertMoney(read.at("/totals/grand_total"), read.get("lines").size() == 1 ? "220" : "551.70"));
    }

    private static JsonNode linesOf(int value) {
        String line = "{\"name\":\"x\",\"amount\":" + value + "}";
        String lines = "[" + String.join(",", Collections.nCopies(value % 4 + 1, line)) + "]";
        return json("{\"total\":" + value + ",\"tax_lines\":" + lines + ",\"fee_lines\":" + lines + "}");
    }

    /** Reads continuously from four clients until 400 sequential writes have finished. */
    private List<JsonNode> readWhileWriting(String path, Call write) throws Exception {
        AtomicBoolean writing = new AtomicBoolean(true);
        List<Future<List<JsonNode>>> readers = new ArrayList<>();
        for (int r = 0; r < 4; r++) {
            readers.add(pool.submit(() -> {
                List<JsonNode> bodies = new ArrayList<>();
                while (writing.get()) {
                    bodies.add(get(path).body());
                }
                return bodies;
            }));
        }
        try {
            for (int i = 1; i <= 400; i++) {
                assertThat(write.run(i).status()).isEqualTo(200);
            }
        } finally {
            writing.set(false);
        }
        List<JsonNode> all = new ArrayList<>();
        for (Future<List<JsonNode>> reader : readers) {
            all.addAll(reader.get(30, TimeUnit.SECONDS));
        }
        return all;
    }

    /** Runs {@code held} in an open DB transaction, proves {@code request} blocks on it, then commits. */
    private Response whileHolding(Runnable held, Supplier<Response> request) {
        CompletableFuture<Response> pending = new TransactionTemplate(transactionManager).execute(status -> {
            held.run();
            CompletableFuture<Response> future = CompletableFuture.supplyAsync(request, pool);
            assertThat(future.copy().completeOnTimeout(null, 700, TimeUnit.MILLISECONDS).join())
                    .as("request should block until the open transaction commits").isNull();
            return future;
        });
        return pending.orTimeout(15, TimeUnit.SECONDS).join();
    }

    private interface Call {
        Response run(int index);
    }

    private List<Response> runTogether(int n, Call call) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int index = i;
            futures.add(pool.submit(() -> {
                start.await();
                return call.run(index);
            }));
        }
        start.countDown();
        List<Response> responses = new ArrayList<>();
        for (Future<Response> future : futures) {
            responses.add(future.get(30, TimeUnit.SECONDS));
        }
        return responses;
    }
}
