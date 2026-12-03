package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterSnapshot;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    @Inject
    public MatchApplicationService(MatchRepository matchRepository,
                                   RankCalculatorClient rankClient,
                                   RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public Match submitMatch(SubmitMatchCommand command, String authToken) {
        // спочатку перевіряємо дані, щоб не смикати інші сервіси дарма
        Match match = Match.submit(
            MatchId.generate(), command.rosterId(), command.playerId(), command.mapName(),
            command.isWin(), command.roundMargin(), command.isAfk(),
            new PlayerStats(command.kills(), command.deaths(), command.assists(), command.combatScore()));

        // матч можна подати тільки для LOCKED ростера
        loadRoster(match.getRosterId(), authToken).ensureAcceptsMatch();

        // рахуємо рейтинг
        var rating = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
            match.isWin(), match.getRoundMargin(), match.getStats().kills(), match.getStats().deaths(),
            match.getStats().assists(), match.getStats().combatScore(), match.isAfk()));
        match.applyRating(new RatingChange(rating.deltaRR(), rating.tierStatus()));
        log.info("submitMatch - rank calc: deltaRR={}, tierStatus={}", rating.deltaRR(), rating.tierStatus());

        // архівуємо ростер до збереження, якщо не вийшло - матч не пишемо
        archiveRoster(match.getRosterId(), authToken);

        // зберігаємо, якщо БД впала - повертаємо ростер назад
        persistOrCompensate(match, authToken);

        log.info("submitMatch - match recorded: matchId={}", match.getId().value());
        return match;
    }

    public List<MatchHistoryEntry> getMatchHistory(String playerId) {
        return matchRepository.findHistoryByPlayerId(playerId);
    }

    private RosterSnapshot loadRoster(String rosterId, String authToken) {
        RosterServiceClient.RosterResponse roster;
        try {
            roster = rosterClient.getRoster(rosterId, authToken);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new MatchSubmissionException(MatchSubmissionException.ROSTER_NOT_FOUND,
                    "Roster not found for roster " + rosterId);
            }
            throw rosterCheckFailed(rosterId, e.getMessage());
        } catch (Exception e) {
            throw rosterCheckFailed(rosterId, e.getMessage());
        }
        if (roster == null) {
            throw rosterCheckFailed(rosterId, "empty response from roster service");
        }
        return new RosterSnapshot(rosterId, roster.status());
    }

    private static MatchSubmissionException rosterCheckFailed(String rosterId, String reason) {
        return new MatchSubmissionException(MatchSubmissionException.ROSTER_CHECK_FAILED,
            "Could not verify roster status for roster " + rosterId + ": " + reason);
    }

    private void archiveRoster(String rosterId, String authToken) {
        try {
            rosterClient.archiveRoster(rosterId, authToken);
            log.info("submitMatch - roster {} archived", rosterId);
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) {
                log.warn("submitMatch - roster {} already archived (409)", rosterId);
                throw new MatchSubmissionException(MatchSubmissionException.MATCH_ALREADY_SUBMITTED,
                    "Match already submitted for roster " + rosterId);
            }
            throw archiveFailed(rosterId, e);
        } catch (Exception e) {
            throw archiveFailed(rosterId, e);
        }
    }

    private static MatchSubmissionException archiveFailed(String rosterId, Exception cause) {
        log.warn("submitMatch - failed to archive roster {}: {}", rosterId, cause.getMessage());
        return new MatchSubmissionException(MatchSubmissionException.ROSTER_ARCHIVE_FAILED,
            "Failed to archive roster " + rosterId + ": " + cause.getMessage());
    }

    private void persistOrCompensate(Match match, String authToken) {
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            try {
                rosterClient.unarchiveRoster(match.getRosterId(), authToken);
                log.info("submitMatch - compensated: roster {} unarchived", match.getRosterId());
            } catch (Exception compensationError) {
                log.warn("submitMatch - compensation failed for roster {}: {}",
                    match.getRosterId(), compensationError.getMessage());
            }
            throw new MatchSubmissionException(MatchSubmissionException.MATCH_PERSISTENCE_FAILED,
                "Failed to persist match: " + e.getMessage());
        }
    }
}
