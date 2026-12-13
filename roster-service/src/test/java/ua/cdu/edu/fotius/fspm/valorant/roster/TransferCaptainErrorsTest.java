package ua.cdu.edu.fotius.fspm.valorant.roster;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import jakarta.inject.Inject;
import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.roster.infrastructure.rest.RosterController;

import static org.junit.jupiter.api.Assertions.*;

@MicronautTest
@DisplayName("Transfer captain errors (lab 2, 1.3)")
class TransferCaptainErrorsTest {

    private static final String ROSTER_ID = "r-test-cap";
    private static final String CAPTAIN_URL = "/api/v1/rosters/" + ROSTER_ID + "/captain";
    private static final String TOKEN = "jwt-token-for-ProGamer#EUW";

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    Jdbi jdbi;

    // ростер з капітаном p-001 (jett) і гравцем p-002 (omen)
    @BeforeEach
    void createRoster() {
        deleteRoster();
        jdbi.useHandle(handle -> handle.createUpdate(
            "INSERT INTO rosters (id, captain_id, map_name, status) VALUES (:id, 'p-001', 'Ascent', 'DRAFT')")
            .bind("id", ROSTER_ID).execute());
        addMember(1, "p-001", "jett");
        addMember(2, "p-002", "omen");
    }

    @AfterEach
    void deleteRoster() {
        jdbi.useHandle(handle -> {
            handle.createUpdate("DELETE FROM roster_members WHERE roster_id = :id").bind("id", ROSTER_ID).execute();
            handle.createUpdate("DELETE FROM rosters WHERE id = :id").bind("id", ROSTER_ID).execute();
        });
    }

    private <T> MutableHttpRequest<T> as(String playerId, MutableHttpRequest<T> request) {
        return request.header("X-Player-Id", playerId).header("Authorization", "Bearer " + TOKEN);
    }

    private void addMember(int slot, String playerId, String agent) {
        client.toBlocking().exchange(as("p-001", HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/agents",
            new RosterController.AddAgentRequest(slot, playerId, agent))), String.class);
    }

    private HttpClientResponseException transferFails(String url, String actorId, String newCaptainId) {
        return assertThrows(HttpClientResponseException.class, () -> client.toBlocking().exchange(
            as(actorId, HttpRequest.PUT(url, new RosterController.TransferCaptainRequest(newCaptainId))), String.class));
    }

    private String captainId() {
        return jdbi.withHandle(handle -> handle.createQuery("SELECT captain_id FROM rosters WHERE id = :id")
            .bind("id", ROSTER_ID).mapTo(String.class).one());
    }

    // у відповіді має бути ErrorDto (code + message) і ніяких деталей про винятки
    private static void assertErrorDto(HttpClientResponseException ex, String expectedCode) {
        String body = ex.getResponse().getBody(String.class).orElse("");
        assertTrue(body.contains("\"code\":\"" + expectedCode + "\""), body);
        assertTrue(body.contains("\"message\":\""), body);
        assertFalse(body.contains("Exception"), body);
        assertFalse(body.contains("stackTrace"), body);
        assertFalse(body.contains("\tat "), body);
        assertFalse(body.contains("ua.cdu.edu"), body);
    }

    @Test
    @DisplayName("GIVEN player who is not the captain WHEN transfers captaincy THEN 403 Forbidden")
    void notCaptainGets403() {
        var ex = transferFails(CAPTAIN_URL, "p-002", "p-001");

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertErrorDto(ex, "FORBIDDEN_NOT_CAPTAIN");
        assertEquals("p-001", captainId());
    }

    @Test
    @DisplayName("GIVEN existing player who is not in this roster WHEN made captain THEN 404 Not Found")
    void playerOutsideRosterGets404() {
        var ex = transferFails(CAPTAIN_URL, "p-001", "p-003");

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertErrorDto(ex, "NOT_FOUND_MEMBER");
        assertEquals("p-001", captainId());
    }

    @Test
    @DisplayName("GIVEN player id that does not exist WHEN made captain THEN 404 Not Found")
    void unknownPlayerGets404() {
        var ex = transferFails(CAPTAIN_URL, "p-001", "p-999");

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertErrorDto(ex, "NOT_FOUND_MEMBER");
    }

    @Test
    @DisplayName("GIVEN roster id that does not exist WHEN transferring THEN 404 Not Found")
    void unknownRosterGets404() {
        var ex = transferFails("/api/v1/rosters/r-no-such/captain", "p-001", "p-002");

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertErrorDto(ex, "ROSTER_NOT_FOUND");
    }

    @Test
    @DisplayName("GIVEN captain WHEN transfers captaincy to himself THEN 400 Bad Request")
    void selfTransferGets400() {
        var ex = transferFails(CAPTAIN_URL, "p-001", "p-001");

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertErrorDto(ex, "SELF_CAPTAIN_TRANSFER");
    }

    @Test
    @DisplayName("GIVEN blank newCaptainId WHEN transferring THEN 400 Bad Request with ErrorDto")
    void blankNewCaptainGets400() {
        var ex = transferFails(CAPTAIN_URL, "p-001", "");

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertErrorDto(ex, "VALIDATION_ERROR");
        assertEquals("p-001", captainId());
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN captain transfers captaincy THEN 409 Conflict")
    void lockedRosterGets409() {
        client.toBlocking().exchange(as("p-001", HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/lock", "")));

        var ex = transferFails(CAPTAIN_URL, "p-001", "p-002");

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertErrorDto(ex, "ROSTER_NOT_IN_DRAFT");
        assertEquals("p-001", captainId());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN captain transfers captaincy THEN 409 Conflict")
    void archivedRosterGets409() {
        client.toBlocking().exchange(as("p-001", HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/archive", "")));

        var ex = transferFails(CAPTAIN_URL, "p-001", "p-002");

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertErrorDto(ex, "ROSTER_NOT_IN_DRAFT");
        assertEquals("p-001", captainId());
    }

    @Test
    @DisplayName("GIVEN captain and a roster member WHEN transferring THEN 200 OK and links move to the new captain")
    void successfulTransferMovesCaptainLinks() {
        var res = client.toBlocking().exchange(
            as("p-001", HttpRequest.PUT(CAPTAIN_URL, new RosterController.TransferCaptainRequest("p-002"))));

        assertEquals(HttpStatus.OK, res.getStatus());
        assertEquals("p-002", captainId());
        String oldCaptainView = client.toBlocking().retrieve(as("p-001", HttpRequest.GET("/api/v1/rosters/" + ROSTER_ID)));
        String newCaptainView = client.toBlocking().retrieve(as("p-002", HttpRequest.GET("/api/v1/rosters/" + ROSTER_ID)));
        assertFalse(oldCaptainView.contains("transfer_captain"), oldCaptainView);
        assertTrue(newCaptainView.contains("transfer_captain"), newCaptainView);
    }
}
