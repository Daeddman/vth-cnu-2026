package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.repository.MatchRepository;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("MatchApplicationService tests (mocks)")
class MatchApplicationServiceTest {

    private static final String TOKEN = "Bearer jwt-token-for-ProGamer#EUW";
    private static final SubmitMatchCommand COMMAND =
        new SubmitMatchCommand("r-101", "p-001", "Ascent", true, 5, 22, 12, 5, 310, false);

    private MatchRepository matchRepository;
    private RankCalculatorClient rankClient;
    private RosterServiceClient rosterClient;
    private MatchApplicationService service;

    @BeforeEach
    void setUp() {
        matchRepository = mock(MatchRepository.class);
        rankClient = mock(RankCalculatorClient.class);
        rosterClient = mock(RosterServiceClient.class);
        service = new MatchApplicationService(matchRepository, rankClient, rosterClient);
    }

    private void givenRosterInStatus(String status) {
        when(rosterClient.getRoster("r-101", TOKEN))
            .thenReturn(new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", status, null, null));
    }

    private void givenRankResult(int deltaRR, String tierStatus) {
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(deltaRR, tierStatus));
    }

    private static HttpClientResponseException httpError(HttpStatus status) {
        return new HttpClientResponseException(status.getReason(), HttpResponse.status(status));
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN match submitted THEN rating is calculated, roster archived, match persisted - in that order")
    void happyPathOrchestratesAllSteps() {
        givenRosterInStatus("LOCKED");
        givenRankResult(25, "PROMOTED");

        Match match = service.submitMatch(COMMAND, TOKEN);

        assertNotNull(match.getId());
        assertEquals(MatchResult.WIN, match.getResult());
        assertEquals(25, match.requireRatingChange().deltaRR());
        assertEquals("PROMOTED", match.requireRatingChange().tierStatus());

        InOrder order = inOrder(rosterClient, rankClient, matchRepository);
        order.verify(rosterClient).getRoster("r-101", TOKEN);
        order.verify(rankClient).calculateRating(any());
        order.verify(rosterClient).archiveRoster("r-101", TOKEN);
        order.verify(matchRepository).save(match);
        verify(rosterClient, never()).unarchiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN match stats WHEN match submitted THEN exactly these stats are sent to Rank Calculator")
    void passesMatchStatsToRankCalculator() {
        givenRosterInStatus("LOCKED");
        givenRankResult(-12, "MAINTAINED");

        service.submitMatch(new SubmitMatchCommand("r-101", "p-001", "Bind", false, 7, 9, 18, 3, 140, true), TOKEN);

        var captor = ArgumentCaptor.forClass(RankCalculatorClient.RankCalculationRequest.class);
        verify(rankClient).calculateRating(captor.capture());
        assertEquals(new RankCalculatorClient.RankCalculationRequest(false, 7, 9, 18, 3, 140, true), captor.getValue());
    }

    @Test
    @DisplayName("GIVEN persisted match WHEN saved THEN repository receives aggregate with command data and rating")
    void persistsAggregateBuiltFromCommand() {
        givenRosterInStatus("LOCKED");
        givenRankResult(20, "MAINTAINED");

        service.submitMatch(COMMAND, TOKEN);

        var captor = ArgumentCaptor.forClass(Match.class);
        verify(matchRepository).save(captor.capture());
        Match saved = captor.getValue();
        assertEquals("r-101", saved.getRosterId());
        assertEquals("p-001", saved.getPlayerId());
        assertEquals("Ascent", saved.getMapName());
        assertEquals(5, saved.getRoundMargin());
        assertEquals(22, saved.getStats().kills());
        assertEquals(20, saved.requireRatingChange().deltaRR());
    }

    @Test
    @DisplayName("GIVEN invalid round margin WHEN match submitted THEN domain rejects before any remote call")
    void invalidInputFailsFastWithoutRemoteCalls() {
        var invalid = new SubmitMatchCommand("r-101", "p-001", "Ascent", true, 0, 22, 12, 5, 310, false);

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(invalid, TOKEN));

        assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
        verifyNoInteractions(rosterClient, rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN match submitted THEN ROSTER_NOT_LOCKED and nothing is calculated, archived or saved")
    void draftRosterIsRejected() {
        givenRosterInStatus("DRAFT");

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals("ROSTER_NOT_LOCKED", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
        verify(rosterClient, never()).archiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN match submitted THEN MATCH_ALREADY_SUBMITTED and nothing is saved")
    void archivedRosterIsRejected() {
        givenRosterInStatus("ARCHIVED");

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals("MATCH_ALREADY_SUBMITTED", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN roster service returns 404 WHEN match submitted THEN ROSTER_NOT_FOUND")
    void rosterNotFound() {
        when(rosterClient.getRoster(anyString(), anyString())).thenThrow(httpError(HttpStatus.NOT_FOUND));

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.ROSTER_NOT_FOUND, ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN roster service is unavailable WHEN match submitted THEN ROSTER_CHECK_FAILED (fail-fast)")
    void rosterServiceUnavailable() {
        when(rosterClient.getRoster(anyString(), anyString())).thenThrow(new RuntimeException("Connection refused"));

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.ROSTER_CHECK_FAILED, ex.getCode());
        assertTrue(ex.getMessage().contains("Connection refused"));
        verifyNoInteractions(rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN roster service returns 5xx WHEN match submitted THEN ROSTER_CHECK_FAILED")
    void rosterServiceServerError() {
        when(rosterClient.getRoster(anyString(), anyString())).thenThrow(httpError(HttpStatus.INTERNAL_SERVER_ERROR));

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.ROSTER_CHECK_FAILED, ex.getCode());
    }

    @Test
    @DisplayName("GIVEN archive returns 409 (race condition) WHEN match submitted THEN MATCH_ALREADY_SUBMITTED and match is not saved")
    void archiveConflictMeansAlreadySubmitted() {
        givenRosterInStatus("LOCKED");
        givenRankResult(25, "PROMOTED");
        doThrow(httpError(HttpStatus.CONFLICT)).when(rosterClient).archiveRoster("r-101", TOKEN);

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.MATCH_ALREADY_SUBMITTED, ex.getCode());
        verifyNoInteractions(matchRepository);
    }

    @Test
    @DisplayName("GIVEN archive fails WHEN match submitted THEN ROSTER_ARCHIVE_FAILED and match is not saved (atomicity)")
    void archiveFailurePreventsPersistence() {
        givenRosterInStatus("LOCKED");
        givenRankResult(25, "PROMOTED");
        doThrow(httpError(HttpStatus.INTERNAL_SERVER_ERROR)).when(rosterClient).archiveRoster("r-101", TOKEN);

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.ROSTER_ARCHIVE_FAILED, ex.getCode());
        verifyNoInteractions(matchRepository);
        verify(rosterClient, never()).unarchiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN DB failure WHEN match submitted THEN roster is unarchived (compensation) and MATCH_PERSISTENCE_FAILED")
    void persistenceFailureTriggersCompensation() {
        givenRosterInStatus("LOCKED");
        givenRankResult(25, "PROMOTED");
        doThrow(new IllegalStateException("DB is down")).when(matchRepository).save(any());

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.MATCH_PERSISTENCE_FAILED, ex.getCode());
        assertTrue(ex.getMessage().contains("DB is down"));
        InOrder order = inOrder(rosterClient);
        order.verify(rosterClient).archiveRoster("r-101", TOKEN);
        order.verify(rosterClient).unarchiveRoster("r-101", TOKEN);
    }

    @Test
    @DisplayName("GIVEN DB failure AND compensation failure WHEN match submitted THEN still MATCH_PERSISTENCE_FAILED")
    void failedCompensationDoesNotHideOriginalError() {
        givenRosterInStatus("LOCKED");
        givenRankResult(25, "PROMOTED");
        doThrow(new IllegalStateException("DB is down")).when(matchRepository).save(any());
        doThrow(new RuntimeException("roster service down")).when(rosterClient).unarchiveRoster("r-101", TOKEN);

        var ex = assertThrows(MatchSubmissionException.class, () -> service.submitMatch(COMMAND, TOKEN));

        assertEquals(MatchSubmissionException.MATCH_PERSISTENCE_FAILED, ex.getCode());
    }

    @Test
    @DisplayName("GIVEN player id WHEN history requested THEN delegates to repository")
    void historyIsReadFromRepository() {
        var history = List.of(new MatchHistoryEntry("m-1", "Ascent", "WIN", 25, "PROMOTED"));
        when(matchRepository.findHistoryByPlayerId("p-001")).thenReturn(history);

        assertEquals(history, service.getMatchHistory("p-001"));
        verifyNoInteractions(rosterClient, rankClient);
    }
}
