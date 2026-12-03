package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerStats;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RatingChange;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterSnapshot;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Match domain tests")
class MatchAggregateTest {

    private static final PlayerStats STATS = new PlayerStats(22, 12, 5, 310);

    private static Match newMatch() {
        return Match.submit(new MatchId("m-1"), "r-101", "p-001", "Ascent", true, 5, false, STATS);
    }

    @Test
    @DisplayName("GIVEN valid input WHEN match is submitted THEN aggregate holds the data and is not rated yet")
    void submitCreatesUnratedMatch() {
        Match match = newMatch();

        assertEquals("m-1", match.getId().value());
        assertEquals("r-101", match.getRosterId());
        assertEquals("p-001", match.getPlayerId());
        assertEquals("Ascent", match.getMapName());
        assertEquals(MatchResult.WIN, match.getResult());
        assertTrue(match.isWin());
        assertEquals(5, match.getRoundMargin());
        assertFalse(match.isAfk());
        assertEquals(STATS, match.getStats());
        assertFalse(match.isRated());
    }

    @Test
    @DisplayName("GIVEN isWin=false WHEN match is submitted THEN result is LOSS")
    void lossIsMappedToLossResult() {
        Match match = Match.submit(MatchId.generate(), "r-101", "p-001", "Ascent", false, 3, false, STATS);
        assertEquals(MatchResult.LOSS, match.getResult());
        assertFalse(match.isWin());
    }

    @Test
    @DisplayName("GIVEN padded text fields WHEN match is submitted THEN values are trimmed")
    void textFieldsAreTrimmed() {
        Match match = Match.submit(MatchId.generate(), " r-101 ", " p-001 ", " Ascent ", true, 5, false, STATS);
        assertEquals("r-101", match.getRosterId());
        assertEquals("p-001", match.getPlayerId());
        assertEquals("Ascent", match.getMapName());
    }

    @ParameterizedTest(name = "roundMargin={0}")
    @ValueSource(ints = {-1, 0, 14, 100})
    @DisplayName("GIVEN round margin outside 1..13 WHEN match is submitted THEN throws INVALID_ROUND_MARGIN")
    void roundMarginOutOfRangeIsRejected(int margin) {
        DomainException ex = assertThrows(DomainException.class,
            () -> Match.submit(MatchId.generate(), "r-101", "p-001", "Ascent", true, margin, false, STATS));
        assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
    }

    @ParameterizedTest(name = "roundMargin={0}")
    @ValueSource(ints = {1, 13})
    @DisplayName("GIVEN boundary round margin WHEN match is submitted THEN it is accepted")
    void roundMarginBoundariesAreAccepted(int margin) {
        assertDoesNotThrow(() -> Match.submit(MatchId.generate(), "r-101", "p-001", "Ascent", true, margin, false, STATS));
    }

    @Test
    @DisplayName("GIVEN blank roster / player / map WHEN match is submitted THEN throws the matching domain code")
    void blankIdentifiersAreRejected() {
        assertEquals("INVALID_ROSTER_ID", assertThrows(DomainException.class,
            () -> Match.submit(MatchId.generate(), " ", "p-001", "Ascent", true, 5, false, STATS)).getCode());
        assertEquals("INVALID_PLAYER_ID", assertThrows(DomainException.class,
            () -> Match.submit(MatchId.generate(), "r-101", null, "Ascent", true, 5, false, STATS)).getCode());
        assertEquals("INVALID_MAP_NAME", assertThrows(DomainException.class,
            () -> Match.submit(MatchId.generate(), "r-101", "p-001", "", true, 5, false, STATS)).getCode());
    }

    @Test
    @DisplayName("GIVEN unrated match WHEN rating is applied THEN match becomes rated")
    void applyRatingMarksMatchAsRated() {
        Match match = newMatch();
        match.applyRating(new RatingChange(25, "PROMOTED"));

        assertTrue(match.isRated());
        assertEquals(new RatingChange(25, "PROMOTED"), match.requireRatingChange());
    }

    @Test
    @DisplayName("GIVEN already rated match WHEN rating is applied again THEN throws MATCH_ALREADY_RATED")
    void ratingCanBeAppliedOnlyOnce() {
        Match match = newMatch();
        match.applyRating(new RatingChange(25, "PROMOTED"));

        DomainException ex = assertThrows(DomainException.class,
            () -> match.applyRating(new RatingChange(-10, "DEMOTED")));
        assertEquals("MATCH_ALREADY_RATED", ex.getCode());
        assertEquals(25, match.requireRatingChange().deltaRR());
    }

    @Test
    @DisplayName("GIVEN unrated match WHEN rating is required THEN throws MATCH_NOT_RATED")
    void unratedMatchHasNoRating() {
        DomainException ex = assertThrows(DomainException.class, () -> newMatch().requireRatingChange());
        assertEquals("MATCH_NOT_RATED", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN PlayerStats Value Object WHEN any value is negative THEN throws INVALID_PLAYER_STATS")
    void negativeStatsAreRejected() {
        assertEquals("INVALID_PLAYER_STATS", assertThrows(DomainException.class, () -> new PlayerStats(-1, 0, 0, 0)).getCode());
        assertEquals("INVALID_PLAYER_STATS", assertThrows(DomainException.class, () -> new PlayerStats(0, -1, 0, 0)).getCode());
        assertEquals("INVALID_PLAYER_STATS", assertThrows(DomainException.class, () -> new PlayerStats(0, 0, -1, 0)).getCode());
        assertEquals("INVALID_PLAYER_STATS", assertThrows(DomainException.class, () -> new PlayerStats(0, 0, 0, -1)).getCode());
        assertDoesNotThrow(() -> new PlayerStats(0, 0, 0, 0));
    }

    @Test
    @DisplayName("GIVEN two identical Value Objects WHEN compared THEN are equal by value")
    void valueObjectsAreEqualByValue() {
        assertEquals(new PlayerStats(1, 2, 3, 4), new PlayerStats(1, 2, 3, 4));
        assertEquals(new RatingChange(20, "MAINTAINED"), new RatingChange(20, " MAINTAINED "));
        assertEquals(new MatchId("m-1"), new MatchId(" m-1 "));
        assertNotEquals(MatchId.generate(), MatchId.generate());
    }

    @Test
    @DisplayName("GIVEN blank MatchId or tier status WHEN created THEN throws domain exception")
    void blankValueObjectsAreRejected() {
        assertEquals("INVALID_MATCH_ID", assertThrows(DomainException.class, () -> new MatchId(" ")).getCode());
        assertEquals("INVALID_RATING_CHANGE", assertThrows(DomainException.class, () -> new RatingChange(10, null)).getCode());
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN checked THEN it accepts a match")
    void lockedRosterAcceptsMatch() {
        assertDoesNotThrow(() -> new RosterSnapshot("r-101", "LOCKED").ensureAcceptsMatch());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN checked THEN throws MATCH_ALREADY_SUBMITTED")
    void archivedRosterRejectsMatch() {
        DomainException ex = assertThrows(DomainException.class,
            () -> new RosterSnapshot("r-101", "ARCHIVED").ensureAcceptsMatch());
        assertEquals("MATCH_ALREADY_SUBMITTED", ex.getCode());
        assertTrue(ex.getMessage().contains("r-101"));
    }

    @ParameterizedTest(name = "status={0}")
    @ValueSource(strings = {"DRAFT", "UNKNOWN", ""})
    @DisplayName("GIVEN roster that is not LOCKED WHEN checked THEN throws ROSTER_NOT_LOCKED")
    void notLockedRosterRejectsMatch(String status) {
        DomainException ex = assertThrows(DomainException.class,
            () -> new RosterSnapshot("r-101", status).ensureAcceptsMatch());
        assertEquals("ROSTER_NOT_LOCKED", ex.getCode());
    }
}
