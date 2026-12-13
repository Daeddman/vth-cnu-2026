package ua.cdu.edu.fotius.fspm.valorant.rank.infrastructure.rest;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.serde.annotation.Serdeable;

// перевірка що сервіс живий, бази тут немає (lab 2, 1.4)
@Controller("/api/v1/health")
public class HealthController {

    @Serdeable public record HealthDto(String status, String service) {}

    @Get
    public HttpResponse<HealthDto> health() {
        return HttpResponse.ok(new HealthDto("UP", "rank-calculator-service"));
    }
}
