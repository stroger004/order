package ch.fhnw.bookstore.order;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.List;

/**
 * Ruft die REST-API der Buchsuche im Catalog-Service auf.
 * Die URL kommt aus der Konfiguration (CatalogProperties).
 * Retry-Statistiken werden über Micrometer unter /actuator/metrics veröffentlicht.
 */
@Service
public class CatalogClient {

    private final RestClient restClient;

    // Retry-Statistiken (sichtbar unter /actuator/metrics)
    private final Counter attempts;
    private final Counter successes;
    private final Counter failures;

    public CatalogClient(CatalogProperties properties, MeterRegistry registry) {
        this.restClient = RestClient.builder()
                .baseUrl(properties.url())
                .build();

        this.attempts = Counter.builder("catalog.retry.attempts")
                .description("Anzahl Aufrufversuche an den Catalog-Service (inkl. Retries)")
                .register(registry);
        this.successes = Counter.builder("catalog.retry.successes")
                .description("Anzahl erfolgreicher Aufrufe an den Catalog-Service")
                .register(registry);
        this.failures = Counter.builder("catalog.retry.failures")
                .description("Anzahl fehlgeschlagener Versuche (lösen einen Retry oder den Fallback aus)")
                .register(registry);
    }

    /**
     * Beispiel: GET http://localhost:8080/api/books?keywords=tolkien ring
     * Bei Verbindungsproblemen oder Serverfehlern (5xx) wird bis zu 3x erneut versucht,
     * mit wachsender Wartezeit: 500 ms, 1 s, 2 s.
     */
    @Retryable(
            includes = {ResourceAccessException.class, HttpServerErrorException.class},
            maxRetries = 3,
            delay = 500,
            multiplier = 2)
    public List<Book> searchBooks(String keywords) {
        attempts.increment(); // jeder Durchlauf = 1 Versuch (auch jeder Retry)
        try {
            List<Book> books = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/books")
                            .queryParam("keywords", keywords)
                            .build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<Book>>() {});
            successes.increment();
            return books != null ? books : List.of();
        } catch (RuntimeException e) {
            failures.increment();
            throw e; // weiterwerfen, damit @Retryable den nächsten Versuch startet
        }
    }
}