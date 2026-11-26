package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.*;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pure Domain Unit Tests: Match & PlayerPerformance Value Objects")
class MatchDomainTest {

    @Test
    @DisplayName("GIVEN ARCHIVED roster status WHEN checked for submission THEN throws ROSTER_ALREADY_ARCHIVED")
    void shouldRejectArchivedRosterSubmission() {
        DomainException ex = assertThrows(DomainException.class,
            () -> Match.ensureRosterReadyForSubmission(new RosterId("r-101"), "ARCHIVED"));
        assertEquals("ROSTER_ALREADY_ARCHIVED", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster status WHEN checked for submission THEN throws ROSTER_NOT_LOCKED")
    void shouldRejectNonLockedRosterSubmission() {
        DomainException ex = assertThrows(DomainException.class,
            () -> Match.ensureRosterReadyForSubmission(new RosterId("r-101"), "DRAFT"));
        assertEquals("ROSTER_NOT_LOCKED", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN out-of-range roundMargin WHEN recording Match THEN throws INVALID_ROUND_MARGIN")
    void shouldValidateRoundMarginRange() {
        var performance = new PlayerPerformance(new PlayerId("p-001"), 20, 10, 5, 280, false, 18, "MAINTAINED");

        DomainException ex = assertThrows(DomainException.class,
            () -> Match.record(new RosterId("r-101"), "Ascent", true, 14, performance));
        assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
    }

    @Test
    @DisplayName("GIVEN negative stats WHEN creating PlayerPerformance THEN throws INVALID_MATCH_STATS")
    void shouldRejectNegativeMatchStats() {
        DomainException ex = assertThrows(DomainException.class,
            () -> new PlayerPerformance(new PlayerId("p-001"), -1, 10, 5, 250, false, 15, "MAINTAINED"));
        assertEquals("INVALID_MATCH_STATS", ex.getCode());
    }
}
