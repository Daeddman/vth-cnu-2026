package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence.DatabaseHealth;

// перевірка що сервіс живий і база відповідає (lab 2, 1.4)
@Controller("/api/v1/health")
public class HealthController {

    private static final String SERVICE = "match-analytics-service";

    private final DatabaseHealth databaseHealth;

    @Inject
    public HealthController(DatabaseHealth databaseHealth) {
        this.databaseHealth = databaseHealth;
    }

    @Serdeable public record HealthDto(String status, String service, String database) {}

    @ExecuteOn(TaskExecutors.BLOCKING)
    @Get
    public HttpResponse<HealthDto> health() {
        if (databaseHealth.isUp()) {
            return HttpResponse.ok(new HealthDto("UP", SERVICE, "UP"));
        }
        // сервіс працює, але без бази користі з нього немає
        return HttpResponse.status(HttpStatus.SERVICE_UNAVAILABLE).body(new HealthDto("DOWN", SERVICE, "DOWN"));
    }
}
