# order

Spring-Boot-Service für den **Order** Bounded Context des Online-Bookstores (Sprint 2 – Warenkorb).

## Starten

Zuerst den Catalog-Service starten (Port 8080), dann:

```bash
mvn spring-boot:run
```

Die Anwendung läuft auf `http://localhost:8081`.

## Resilienz: Retry und Fallback (Aufgabe 9)

### Umgesetzt

- **Retry:** Vorübergehende Fehler (Verbindungsfehler, Timeouts, HTTP 5xx) werden mit `@Retryable` bis zu 3x wiederholt, mit wachsender Wartezeit (500 ms, 1 s, 2 s). Bei Client-Fehlern (4xx) wird nicht wiederholt, da ein erneuter Versuch dort nichts bringt.
- **Fallback (Graceful Degradation):** Schlagen alle Versuche fehl, fängt der `CatalogController` die Exception ab. Statt einer Fehlerseite sieht der Benutzer eine leere Resultatliste und die Meldung „Der Catalog-Service ist nicht erreichbar.“ Die Seite bleibt bedienbar, und der Warenkorb funktioniert weiter, da er in der Session des Order Service liegt.
- **Tests:** `CatalogClientRetryTest` simuliert mit einem Fake-Catalog-Server Ausfälle und prüft die Anzahl Aufrufe (erfolgreicher Retry, Abbruch nach maximalen Retries, kein Retry bei 4xx).

### Weitere mögliche Massnahmen

- **Cache:** Zuletzt erfolgreiche Suchresultate zwischenspeichern und bei einem Ausfall anzeigen, mit dem Hinweis, dass die Daten eventuell nicht aktuell sind.
- **Circuit Breaker:** Nach mehreren Fehlern für eine gewisse Zeit keine Anfragen mehr an den Catalog schicken, damit Benutzer nicht bei jedem Aufruf auf alle Retries warten und der Catalog nicht zusätzlich belastet wird.
- **Timeouts:** Kurze Verbindungs- und Lese-Timeouts setzen, damit ein hängender Catalog den Order Service nicht blockiert.
- **Betrieb:** Health Checks, automatischer Neustart des Containers (z. B. `restart: unless-stopped` in Docker Compose) sowie Monitoring/Alerting, damit ein Ausfall schnell bemerkt wird.
