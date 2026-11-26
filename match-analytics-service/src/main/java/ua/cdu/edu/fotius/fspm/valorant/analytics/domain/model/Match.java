package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

import java.util.Objects;

public class Match {
    public static final int MIN_ROUND_MARGIN = 1;
    public static final int MAX_ROUND_MARGIN = 13;

    private final MatchId id;
    private final RosterId rosterId;
    private final String mapName;
    private final MatchResult result;
    private final int roundMargin;
    private final PlayerPerformance performance;

    public Match(MatchId id,
                 RosterId rosterId,
                 String mapName,
                 MatchResult result,
                 int roundMargin,
                 PlayerPerformance performance) {
        if (mapName == null || mapName.isBlank()) {
            throw new DomainException("INVALID_MAP_NAME", "Map name is required");
        }
        if (roundMargin < MIN_ROUND_MARGIN || roundMargin > MAX_ROUND_MARGIN) {
            throw new DomainException(
                "INVALID_ROUND_MARGIN",
                "roundMargin must be between " + MIN_ROUND_MARGIN + " and " + MAX_ROUND_MARGIN
            );
        }
        this.id = Objects.requireNonNull(id, "MatchId cannot be null");
        this.rosterId = Objects.requireNonNull(rosterId, "RosterId cannot be null");
        this.mapName = mapName.trim();
        this.result = Objects.requireNonNull(result, "MatchResult cannot be null");
        this.roundMargin = roundMargin;
        this.performance = Objects.requireNonNull(performance, "PlayerPerformance cannot be null");
    }

    public static Match record(RosterId rosterId,
                               String mapName,
                               boolean isWin,
                               int roundMargin,
                               PlayerPerformance performance) {
        return new Match(
            MatchId.generate(),
            rosterId,
            mapName,
            MatchResult.fromWin(isWin),
            roundMargin,
            performance
        );
    }

    public static void ensureRosterReadyForSubmission(RosterId rosterId, String rosterStatus) {
        if ("ARCHIVED".equals(rosterStatus)) {
            throw new DomainException(
                "ROSTER_ALREADY_ARCHIVED",
                "Match already submitted for roster " + rosterId.value()
            );
        }
        if (!"LOCKED".equals(rosterStatus)) {
            throw new DomainException(
                "ROSTER_NOT_LOCKED",
                "Roster must be LOCKED before match submission (current status: " + rosterStatus + ")"
            );
        }
    }

    public MatchId getId() { return id; }
    public RosterId getRosterId() { return rosterId; }
    public String getMapName() { return mapName; }
    public MatchResult getResult() { return result; }
    public int getRoundMargin() { return roundMargin; }
    public PlayerPerformance getPerformance() { return performance; }
}
