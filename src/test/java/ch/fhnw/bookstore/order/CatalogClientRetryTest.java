package ch.fhnw.bookstore.order;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Testet das Retry im CatalogClient mit einem Fake-Catalog-Server,
 * der absichtlich Fehler zurückgibt und die Aufrufe zählt.
 */
@SpringBootTest
class CatalogClientRetryTest {

    private static final AtomicInteger aufrufe = new AtomicInteger();
    private static volatile int anzahlFehler;   // so oft antwortet der Server mit einem Fehler
    private static volatile int fehlerStatus;   // HTTP-Status des Fehlers, z. B. 503

    private static final HttpServer fakeCatalog;

    static {
        try {
            fakeCatalog = HttpServer.create(new InetSocketAddress(0), 0); // freier Port
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        fakeCatalog.createContext("/api/books", exchange -> {
            int nummer = aufrufe.incrementAndGet();
            int status;
            byte[] body;
            if (nummer <= anzahlFehler) {
                status = fehlerStatus;
                body = "Fehler".getBytes(StandardCharsets.UTF_8);
            } else {
                status = 200;
                body = """
                        [{"isbn":"978-3-608-93984-2","title":"Der Herr der Ringe",
                          "description":"Fantasy","author":"J.R.R. Tolkien"}]
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
            }
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        fakeCatalog.start();
    }

    @DynamicPropertySource
    static void catalogUrl(DynamicPropertyRegistry registry) {
        registry.add("catalog.url", () -> "http://localhost:" + fakeCatalog.getAddress().getPort());
    }

    @AfterAll
    static void stopFakeCatalog() {
        fakeCatalog.stop(0);
    }

    @Autowired
    private CatalogClient catalogClient;

    @BeforeEach
    void reset() {
        aufrufe.set(0);
    }

    @Test
    void retryRettetDenAufrufNachVoruebergehendemAusfall() {
        anzahlFehler = 2;
        fehlerStatus = 503;

        List<Book> books = catalogClient.searchBooks("tolkien");

        assertEquals(1, books.size());
        assertEquals(3, aufrufe.get(), "2 Fehlversuche + 1 erfolgreicher Versuch");
    }

    @Test
    void gibtNachMaximalenRetriesAufUndWirftException() {
        anzahlFehler = Integer.MAX_VALUE; // Catalog ist dauerhaft kaputt
        fehlerStatus = 503;

        assertThrows(HttpServerErrorException.class, () -> catalogClient.searchBooks("tolkien"));
        assertEquals(4, aufrufe.get(), "1 Versuch + 3 Retries");
    }

    @Test
    void keinRetryBeiClientFehler() {
        anzahlFehler = Integer.MAX_VALUE;
        fehlerStatus  = 400;

        assertThrows(HttpClientErrorException.class, () -> catalogClient.searchBooks("tolkien"));
        assertEquals(1, aufrufe.get(), "Bei 4xx wird nicht wiederholt");
    }
}