package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import java.util.Objects;

// сам матч, тут всі перевірки
public class Match {
    public static final int MIN_ROUND_MARGIN = 1;
    public static final int MAX_ROUND_MARGIN = 13;

    private final MatchId id;
    private final String rosterId;
    private final String playerId;
    private final String mapName;
    private final MatchResult result;
    private final int roundMargin;
    private final boolean afk;
    private final PlayerStats stats;
    private RatingChange ratingChange;

    public Match(MatchId id, String rosterId, String playerId, String mapName, MatchResult result,
                 int roundMargin, boolean afk, PlayerStats stats, RatingChange ratingChange) {
        if (rosterId == null || rosterId.isBlank()) {
            throw new DomainException("INVALID_ROSTER_ID", "Roster id is required");
        }
        if (playerId == null || playerId.isBlank()) {
            throw new DomainException("INVALID_PLAYER_ID", "Player id is required");
        }
        if (mapName == null || mapName.isBlank()) {
            throw new DomainException("INVALID_MAP_NAME", "Map name is required");
        }
        if (roundMargin < MIN_ROUND_MARGIN || roundMargin > MAX_ROUND_MARGIN) {
            throw new DomainException("INVALID_ROUND_MARGIN",
                "Round margin must be between " + MIN_ROUND_MARGIN + " and " + MAX_ROUND_MARGIN);
        }
        this.id = Objects.requireNonNull(id);
        this.rosterId = rosterId.trim();
        this.playerId = playerId.trim();
        this.mapName = mapName.trim();
        this.result = Objects.requireNonNull(result);
        this.roundMargin = roundMargin;
        this.afk = afk;
        this.stats = Objects.requireNonNull(stats);
        this.ratingChange = ratingChange;
    }

    public static Match submit(MatchId id, String rosterId, String playerId, String mapName,
                               boolean isWin, int roundMargin, boolean afk, PlayerStats stats) {
        return new Match(id, rosterId, playerId, mapName, MatchResult.fromWin(isWin), roundMargin, afk, stats, null);
    }

    // рейтинг ставиться один раз
    public void applyRating(RatingChange ratingChange) {
        if (this.ratingChange != null) {
            throw new DomainException("MATCH_ALREADY_RATED", "Rating has already been applied to match " + id.value());
        }
        this.ratingChange = Objects.requireNonNull(ratingChange);
    }

    public boolean isRated() {
        return ratingChange != null;
    }

    public RatingChange requireRatingChange() {
        if (ratingChange == null) {
            throw new DomainException("MATCH_NOT_RATED", "Match " + id.value() + " has no rating applied yet");
        }
        return ratingChange;
    }

    public MatchId getId() { return id; }
    public String getRosterId() { return rosterId; }
    public String getPlayerId() { return playerId; }
    public String getMapName() { return mapName; }
    public MatchResult getResult() { return result; }
    public boolean isWin() { return result == MatchResult.WIN; }
    public int getRoundMargin() { return roundMargin; }
    public boolean isAfk() { return afk; }
    public PlayerStats getStats() { return stats; }
}
