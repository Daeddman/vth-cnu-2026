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
@DisplayName("Roster invariants over HTTP (lab 1, step 04)")
class RosterInvariantsHttpTest {

    private static final String ROSTER_ID = "r-test-inv";
    private static final String TOKEN = "jwt-token-for-ProGamer#EUW";
    private static final String[] AGENTS = {"jett", "omen", "sage", "sova", "viper"};

    @Inject
    @Client("/")
    HttpClient client;

    @Inject
    Jdbi jdbi;

    @BeforeEach
    void createRoster() {
        deleteRoster();
        jdbi.useHandle(handle -> handle.createUpdate(
            "INSERT INTO rosters (id, captain_id, map_name, status) VALUES (:id, 'p-001', 'Ascent', 'DRAFT')")
            .bind("id", ROSTER_ID).execute());
    }

    @AfterEach
    void deleteRoster() {
        jdbi.useHandle(handle -> {
            handle.createUpdate("DELETE FROM roster_members WHERE roster_id = :id").bind("id", ROSTER_ID).execute();
            handle.createUpdate("DELETE FROM rosters WHERE id = :id").bind("id", ROSTER_ID).execute();
        });
    }

    private <T> MutableHttpRequest<T> authorized(MutableHttpRequest<T> request) {
        return request.header("X-Player-Id", "p-001").header("Authorization", "Bearer " + TOKEN);
    }

    private void addMembers(int count) {
        for (int slot = 1; slot <= count; slot++) {
            client.toBlocking().exchange(authorized(HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/agents",
                new RosterController.AddAgentRequest(slot, "p-00" + slot, AGENTS[slot - 1]))), String.class);
        }
    }

    private void lock() {
        client.toBlocking().exchange(authorized(HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/lock", "")));
    }

    private String rosterJson() {
        return client.toBlocking().retrieve(authorized(HttpRequest.GET("/api/v1/rosters/" + ROSTER_ID)));
    }

    private static String errorBody(HttpClientResponseException ex) {
        return ex.getResponse().getBody(String.class).orElse("");
    }

    @Test
    @DisplayName("GIVEN DRAFT roster with 5 agents WHEN 6th agent is posted THEN 409 Conflict with ROSTER_FULL")
    void sixthAgentIsRejectedWith409() {
        addMembers(5);

        var ex = assertThrows(HttpClientResponseException.class, () -> client.toBlocking().exchange(
            authorized(HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/agents",
                new RosterController.AddAgentRequest(5, "p-005", "reyna"))), String.class));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(errorBody(ex).contains("ROSTER_FULL"), errorBody(ex));
        assertFalse(rosterJson().contains("reyna"));
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN agent is posted THEN 409 Conflict with ROSTER_NOT_IN_DRAFT")
    void addingAgentToLockedRosterIsRejectedWith409() {
        addMembers(2);
        lock();

        var ex = assertThrows(HttpClientResponseException.class, () -> client.toBlocking().exchange(
            authorized(HttpRequest.POST("/api/v1/rosters/" + ROSTER_ID + "/agents",
                new RosterController.AddAgentRequest(3, "p-003", "sage"))), String.class));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(errorBody(ex).contains("ROSTER_NOT_IN_DRAFT"), errorBody(ex));
        assertFalse(rosterJson().contains("sage"));
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN agent is deleted THEN 409 Conflict and the agent stays in the roster")
    void removingAgentFromLockedRosterIsRejectedWith409() {
        addMembers(2);
        lock();

        var ex = assertThrows(HttpClientResponseException.class, () -> client.toBlocking().exchange(
            authorized(HttpRequest.DELETE("/api/v1/rosters/" + ROSTER_ID + "/agents/omen")), String.class));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertTrue(errorBody(ex).contains("ROSTER_NOT_IN_DRAFT"), errorBody(ex));
        assertTrue(rosterJson().contains("omen"));
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN fetched THEN _links no longer offer add_agent / remove_agent / lock_in")
    void lockedRosterHidesEditLinks() {
        addMembers(2);
        String draft = rosterJson();
        assertTrue(draft.contains("add_agent") && draft.contains("remove_agent_omen") && draft.contains("lock_in"));

        lock();

        String locked = rosterJson();
        assertFalse(locked.contains("add_agent"));
        assertFalse(locked.contains("remove_agent_"));
        assertFalse(locked.contains("lock_in"));
        assertTrue(locked.contains("unlock"));
    }
}
