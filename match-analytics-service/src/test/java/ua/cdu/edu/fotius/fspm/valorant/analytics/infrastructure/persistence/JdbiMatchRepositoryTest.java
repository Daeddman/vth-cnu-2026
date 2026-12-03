package ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence;

import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@MicronautTest
@DisplayName("JdbiMatchRepository tests (real DB)")
class JdbiMatchRepositoryTest {

    @Inject
    MatchRepository repository;

    private static Match ratedMatch(String playerId, boolean isWin, int deltaRR, String tier) {
        Match match = Match.submit(MatchId.generate(), "r-101", playerId, "Ascent", isWin, 5, false,
            new PlayerStats(22, 12, 5, 310));
        match.applyRating(new RatingChange(deltaRR, tier));
        return match;
    }

    @Test
    @DisplayName("GIVEN rated match WHEN saved THEN it appears in the player's history")
    void savedMatchIsReturnedInHistory() {
        String playerId = "p-" + UUID.randomUUID().toString().substring(0, 8);
        Match match = ratedMatch(playerId, true, 25, "PROMOTED");

        repository.save(match);

        List<MatchHistoryEntry> history = repository.findHistoryByPlayerId(playerId);
        assertEquals(List.of(new MatchHistoryEntry(match.getId().value(), "Ascent", "WIN", 25, "PROMOTED")), history);
    }

    @Test
    @DisplayName("GIVEN matches of two players WHEN history requested THEN only own matches are returned")
    void historyIsFilteredByPlayer() {
        String first = "p-" + UUID.randomUUID().toString().substring(0, 8);
        String second = "p-" + UUID.randomUUID().toString().substring(0, 8);
        repository.save(ratedMatch(first, true, 20, "MAINTAINED"));
        repository.save(ratedMatch(first, false, -15, "MAINTAINED"));
        repository.save(ratedMatch(second, true, 30, "PROMOTED"));

        assertEquals(2, repository.findHistoryByPlayerId(first).size());
        assertEquals(1, repository.findHistoryByPlayerId(second).size());
    }

    @Test
    @DisplayName("GIVEN unknown player WHEN history requested THEN empty list")
    void unknownPlayerHasEmptyHistory() {
        assertTrue(repository.findHistoryByPlayerId("p-none-" + UUID.randomUUID()).isEmpty());
    }

    @Test
    @DisplayName("GIVEN unrated match WHEN saved THEN rejected with MATCH_NOT_RATED and nothing is stored")
    void unratedMatchCannotBeSaved() {
        String playerId = "p-" + UUID.randomUUID().toString().substring(0, 8);
        Match unrated = Match.submit(MatchId.generate(), "r-101", playerId, "Ascent", true, 5, false,
            new PlayerStats(1, 1, 1, 100));

        DomainException ex = assertThrows(DomainException.class, () -> repository.save(unrated));

        assertEquals("MATCH_NOT_RATED", ex.getCode());
        assertTrue(repository.findHistoryByPlayerId(playerId).isEmpty());
    }
}
