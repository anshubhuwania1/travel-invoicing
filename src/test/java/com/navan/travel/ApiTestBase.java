package com.navan.travel;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;

/** Drives the real HTTP API against a file-backed H2 database in target/test-db. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class ApiTestBase {

    static final Path FIXTURES = Path.of("fixtures/task-b");
    /** Sends and reads decimals exactly as written, so round-trip assertions mean something. */
    static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Path DB_DIR = createDbDir();

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    record Response(int status, JsonNode body) {
        String id() {
            return body.path("id").asText();
        }
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:h2:file:" + DB_DIR.resolve("test") + ";LOCK_TIMEOUT=5000");
    }

    @BeforeEach
    void cleanDatabase() {
        for (String table : new String[] {"invoice_line_tax", "invoice_line_fee", "invoice_line", "invoice",
            "transaction_tax_line", "transaction_fee_line", "transactions"}) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    Response get(String path) {
        return send("GET", path, null);
    }

    Response post(String path, JsonNode body) {
        return send("POST", path, body.toString());
    }

    Response patch(String path, JsonNode body) {
        return send("PATCH", path, body.toString());
    }

    Response delete(String path) {
        return send("DELETE", path, null);
    }

    Response send(String method, String path, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), JSON.readTree(response.body()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    static ObjectNode seed(String name) {
        return (ObjectNode) fixture("seed-payloads.json").get(name);
    }

    static JsonNode fixture(String file) {
        try {
            return JSON.readTree(FIXTURES.resolve(file).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static ObjectNode json(String text) {
        try {
            return (ObjectNode) JSON.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String createSeed(String name) {
        return create(seed(name));
    }

    String create(JsonNode body) {
        Response response = post("/transactions", body);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(201);
        return response.id();
    }

    Response invoice(String... ids) {
        return post("/invoices", idsBody(ids));
    }

    static ObjectNode idsBody(String... ids) {
        ObjectNode body = JSON.createObjectNode();
        ArrayNode array = body.putArray("transaction_ids");
        for (String id : ids) {
            array.add(id);
        }
        return body;
    }

    int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    static void assertMoney(JsonNode actual, String expected) {
        assertThat(actual.isNumber()).as("expected a number but was %s", actual).isTrue();
        assertThat(actual.decimalValue()).isEqualByComparingTo(new BigDecimal(expected));
    }

    /** Starts each run empty and leaves the last test's data in target/test-db for inspection. */
    private static Path createDbDir() {
        try {
            Path dir = Path.of("target", "test-db").toAbsolutePath();
            FileSystemUtils.deleteRecursively(dir);
            return Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
