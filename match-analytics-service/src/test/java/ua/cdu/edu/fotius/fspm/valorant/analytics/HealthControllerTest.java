package ua.cdu.edu.fotius.fspm.valorant.analytics;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@MicronautTest
@DisplayName("Health endpoint (lab 2, 1.4)")
class HealthControllerTest {

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    @DisplayName("GIVEN running service and DB WHEN GET /api/v1/health without token THEN 200 OK and status UP")
    void healthIsUpWithoutToken() {
        var res = client.toBlocking().exchange(HttpRequest.GET("/api/v1/health"), String.class);

        assertEquals(HttpStatus.OK, res.getStatus());
        String body = res.body();
        assertTrue(body.contains("\"status\":\"UP\""), body);
        assertTrue(body.contains("\"service\":\"match-analytics-service\""), body);
        assertTrue(body.contains("\"database\":\"UP\""), body);
    }
}
