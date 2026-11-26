package ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model;

import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;

import java.util.Objects;

public record PlayerPerformance(
        PlayerId playerId,
        int kills,
        int deaths,
        int assists,
        int combatScore,
        boolean isAfk,
        int deltaRR,
        String tierStatus
) {
    public PlayerPerformance {
        Objects.requireNonNull(playerId, "PlayerId cannot be null");
        if (kills < 0 || deaths < 0 || assists < 0 || combatScore < 0) {
            throw new DomainException("INVALID_MATCH_STATS", "Match statistics cannot be negative");
        }
        if (deaths > 24) {
            throw new DomainException("IMPOSSIBLE_MATCH_STATS", "Deaths cannot exceed 24 in a regulation match");
        }
        if (tierStatus == null || tierStatus.isBlank()) {
            throw new DomainException("INVALID_TIER_STATUS", "Tier status cannot be null or blank");
        }
        tierStatus = tierStatus.trim();
    }
}
