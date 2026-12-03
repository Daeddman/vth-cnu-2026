package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

public record RatingChange(int deltaRR, String tierStatus) {

    public RatingChange {
        if (tierStatus == null || tierStatus.isBlank()) {
            throw new DomainException("INVALID_RATING_CHANGE", "Tier status is required");
        }
        tierStatus = tierStatus.trim();
    }
}
