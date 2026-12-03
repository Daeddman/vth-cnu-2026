package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.rest;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.exceptions.HttpStatusException;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Inject;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchSubmissionException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.SubmitMatchCommand;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;

@Controller("/api/v1/matches")
public class MatchController {

    private static final Logger log = LoggerFactory.getLogger(MatchController.class);

    private final MatchApplicationService matchService;

    @Inject
    public MatchController(MatchApplicationService matchService) {
        this.matchService = matchService;
    }

    @Serdeable public record MatchSubmissionRequest(String rosterId, String playerId, String mapName, boolean isWin, int roundMargin, int kills, int deaths, int assists, int combatScore, boolean isAfk) {}
    @Serdeable public record MatchSubmissionResponse(String matchId, int deltaRR, String tierStatus) {}
    @Serdeable public record MatchHistoryItemDto(String matchId, String mapName, String result, int deltaRR, String tierStatus) {}

    @ExecuteOn(TaskExecutors.BLOCKING)
    @Post("/submit")
    public MatchSubmissionResponse submitMatch(@Body MatchSubmissionRequest request,
                                               @Header("Authorization") Optional<String> authHeader) {
        log.info("POST /matches/submit - rosterId={}, playerId={}, map={}, isWin={}, kills={}, deaths={}, assists={}, combatScore={}",
            request.rosterId(), request.playerId(), request.mapName(), request.isWin(),
            request.kills(), request.deaths(), request.assists(), request.combatScore());

        // Require authentication — header must be present and carry a Bearer token
        String token = authHeader
            .filter(h -> !h.isBlank() && h.startsWith("Bearer "))
            .orElseThrow(() -> {
                log.warn("POST /matches/submit - missing or invalid Authorization header, rejecting");
                return new HttpStatusException(HttpStatus.UNAUTHORIZED, "Missing or invalid Bearer token");
            });

        try {
            Match match = matchService.submitMatch(new SubmitMatchCommand(
                request.rosterId(), request.playerId(), request.mapName(), request.isWin(), request.roundMargin(),
                request.kills(), request.deaths(), request.assists(), request.combatScore(), request.isAfk()), token);
            RatingChange rating = match.requireRatingChange();
            return new MatchSubmissionResponse(match.getId().value(), rating.deltaRR(), rating.tierStatus());
        } catch (DomainException e) {
            throw toHttpError(e.getCode(), e.getMessage());
        } catch (MatchSubmissionException e) {
            throw toHttpError(e.getCode(), e.getMessage());
        }
    }

    @Get("/history/{playerId}")
    public HttpResponse<List<MatchHistoryItemDto>> getMatchHistory(String playerId) {
        log.info("GET /matches/history/{}", playerId);
        List<MatchHistoryItemDto> history = matchService.getMatchHistory(playerId).stream()
            .map(e -> new MatchHistoryItemDto(e.matchId(), e.mapName(), e.result(), e.deltaRR(), e.tierStatus()))
            .toList();
        log.info("GET /matches/history/{} - {} matches found", playerId, history.size());
        return HttpResponse.ok(history);
    }

    // код помилки -> http статус
    private static HttpStatusException toHttpError(String code, String message) {
        HttpStatus status = switch (code) {
            case "MATCH_ALREADY_SUBMITTED" -> HttpStatus.CONFLICT;
            case "MATCH_PERSISTENCE_FAILED" -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.BAD_REQUEST;
        };
        log.warn("POST /matches/submit - rejected: {} ({}) - {}", status.getCode(), code, message);
        return new HttpStatusException(status, message);
    }
}
