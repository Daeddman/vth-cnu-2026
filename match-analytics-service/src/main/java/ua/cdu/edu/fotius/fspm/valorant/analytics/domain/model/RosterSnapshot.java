package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

// статус ростера, який прийшов з roster-service
public record RosterSnapshot(String rosterId, String status) {

    public static final String LOCKED = "LOCKED";
    public static final String ARCHIVED = "ARCHIVED";

    public RosterSnapshot {
        if (rosterId == null || rosterId.isBlank()) {
            throw new DomainException("INVALID_ROSTER_ID", "Roster id is required");
        }
    }

    public void ensureAcceptsMatch() {
        if (ARCHIVED.equals(status)) {
            throw new DomainException("MATCH_ALREADY_SUBMITTED", "Match already submitted for roster " + rosterId);
        }
        if (!LOCKED.equals(status)) {
            throw new DomainException("ROSTER_NOT_LOCKED",
                "Roster must be LOCKED before match submission (current status: " + status + ")");
        }
    }
}
