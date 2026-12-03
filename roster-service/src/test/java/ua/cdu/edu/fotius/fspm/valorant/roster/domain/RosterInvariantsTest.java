package ua.cdu.edu.fotius.fspm.valorant.roster.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.roster.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.roster.domain.model.*;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Roster invariants (lab 1, step 04)")
class RosterInvariantsTest {

    private static final PlayerId CAPTAIN = new PlayerId("p-001");
    private static final String[] AGENTS = {"jett", "omen", "sage", "sova", "viper"};

    private static Roster draftWithMembers(int count) {
        Roster roster = Roster.createDraft(new RosterId("r-1"), CAPTAIN, "Ascent");
        for (int slot = 1; slot <= count; slot++) {
            roster.addAgent(new AgentPick(slot, new AgentKey(AGENTS[slot - 1]), new PlayerId("p-00" + slot)), "Tag#" + slot);
        }
        return roster;
    }

    @Test
    @DisplayName("GIVEN DRAFT roster with 5 members WHEN 6th agent is added THEN throws ROSTER_FULL and roster is unchanged")
    void shouldRejectSixthMember() {
        Roster roster = draftWithMembers(5);

        DomainException ex = assertThrows(DomainException.class,
            () -> roster.addAgent(new AgentPick(5, new AgentKey("reyna"), new PlayerId("p-006")), "Tag#6"));

        assertEquals("ROSTER_FULL", ex.getCode());
        assertEquals(Roster.MAX_MEMBERS, roster.getMembers().size());
    }

    @Test
    @DisplayName("GIVEN full roster WHEN next free slot is requested THEN throws ROSTER_FULL")
    void shouldHaveNoFreeSlotWhenFull() {
        assertEquals("ROSTER_FULL",
            assertThrows(DomainException.class, () -> draftWithMembers(5).nextAvailableSlot()).getCode());
        assertEquals(3, draftWithMembers(2).nextAvailableSlot());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN slot is already taken THEN throws SLOT_OCCUPIED")
    void shouldRejectOccupiedSlot() {
        Roster roster = draftWithMembers(2);

        DomainException ex = assertThrows(DomainException.class,
            () -> roster.addAgent(new AgentPick(2, new AgentKey("sage"), new PlayerId("p-003")), "Tag#3"));
        assertEquals("SLOT_OCCUPIED", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN same player picks twice THEN throws DUPLICATE_PLAYER")
    void shouldRejectDuplicatePlayer() {
        Roster roster = draftWithMembers(2);

        DomainException ex = assertThrows(DomainException.class,
            () -> roster.addAgent(new AgentPick(3, new AgentKey("sage"), new PlayerId("p-002")), "Tag#2"));
        assertEquals("DUPLICATE_PLAYER", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN agent is added THEN throws ROSTER_NOT_IN_DRAFT")
    void shouldRejectAddingAgentToLockedRoster() {
        Roster roster = draftWithMembers(2);
        roster.lockIn(CAPTAIN);

        DomainException ex = assertThrows(DomainException.class,
            () -> roster.addAgent(new AgentPick(3, new AgentKey("sage"), new PlayerId("p-003")), "Tag#3"));

        assertEquals("ROSTER_NOT_IN_DRAFT", ex.getCode());
        assertEquals(2, roster.getMembers().size());
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN agent is removed THEN throws ROSTER_NOT_IN_DRAFT")
    void shouldRejectRemovingAgentFromLockedRoster() {
        Roster roster = draftWithMembers(2);
        roster.lockIn(CAPTAIN);

        DomainException ex = assertThrows(DomainException.class, () -> roster.removeMemberByAgent(new AgentKey("omen")));

        assertEquals("ROSTER_NOT_IN_DRAFT", ex.getCode());
        assertEquals(2, roster.getMembers().size());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster with 1 member WHEN captain locks in THEN throws INSUFFICIENT_MEMBERS")
    void shouldRequireMinimumMembersToLock() {
        Roster roster = draftWithMembers(1);

        assertEquals("INSUFFICIENT_MEMBERS",
            assertThrows(DomainException.class, () -> roster.lockIn(CAPTAIN)).getCode());
        assertEquals(RosterStatus.DRAFT, roster.getStatus());
    }

    @Test
    @DisplayName("GIVEN roster lifecycle WHEN DRAFT -> LOCKED -> ARCHIVED THEN each transition is applied and repeats are rejected")
    void shouldFollowStateMachine() {
        Roster roster = draftWithMembers(5);

        roster.lockIn(CAPTAIN);
        assertEquals(RosterStatus.LOCKED, roster.getStatus());
        assertEquals("ROSTER_NOT_IN_DRAFT",
            assertThrows(DomainException.class, () -> roster.lockIn(CAPTAIN)).getCode());

        roster.archive();
        assertEquals(RosterStatus.ARCHIVED, roster.getStatus());
        assertEquals("ROSTER_ALREADY_ARCHIVED",
            assertThrows(DomainException.class, roster::archive).getCode());
        assertEquals("INVALID_STATE_TRANSITION",
            assertThrows(DomainException.class, () -> roster.unlock(CAPTAIN)).getCode());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN agent is added THEN throws ROSTER_NOT_IN_DRAFT")
    void shouldRejectChangesToArchivedRoster() {
        Roster roster = draftWithMembers(2);
        roster.archive();

        assertEquals("ROSTER_NOT_IN_DRAFT", assertThrows(DomainException.class,
            () -> roster.addAgent(new AgentPick(3, new AgentKey("sage"), new PlayerId("p-003")), "Tag#3")).getCode());
    }
}
