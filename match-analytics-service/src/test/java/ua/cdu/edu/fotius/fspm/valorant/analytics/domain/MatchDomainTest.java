package ua.cdu.edu.fotius.fspm.valorant.analytics.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.*;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Pure Domain Unit Tests: Match & Value Objects")
class MatchDomainTest {

    private static PlayerPerformance validPerformance() {
        return new PlayerPerformance(new PlayerId("p-001"), 20, 10, 5, 280, false, 18, "MAINTAINED");
    }

    @Nested
    @DisplayName("Roster submission precondition")
    class RosterPreconditionTests {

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
        @DisplayName("GIVEN null roster status WHEN checked for submission THEN throws ROSTER_NOT_LOCKED")
        void shouldRejectNullRosterStatus() {
            DomainException ex = assertThrows(DomainException.class,
                () -> Match.ensureRosterReadyForSubmission(new RosterId("r-101"), null));
            assertEquals("ROSTER_NOT_LOCKED", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN LOCKED roster status WHEN checked for submission THEN succeeds")
        void shouldAllowLockedRosterSubmission() {
            assertDoesNotThrow(() -> Match.ensureRosterReadyForSubmission(new RosterId("r-101"), "LOCKED"));
        }
    }

    @Nested
    @DisplayName("Match aggregate invariants")
    class MatchAggregateTests {

        @Test
        @DisplayName("GIVEN valid inputs WHEN recording Match THEN generates id, trims mapName, and maps WIN/LOSS")
        void shouldRecordValidMatch() {
            Match match = Match.record(new RosterId("r-101"), "  Ascent ", false, 1, validPerformance());

            assertNotNull(match.getId());
            assertFalse(match.getId().value().isBlank());
            assertEquals("r-101", match.getRosterId().value());
            assertEquals("Ascent", match.getMapName());
            assertEquals(MatchResult.LOSS, match.getResult());
            assertEquals(1, match.getRoundMargin());
        }

        @Test
        @DisplayName("GIVEN blank mapName WHEN recording Match THEN throws INVALID_MAP_NAME")
        void shouldRejectBlankMapName() {
            DomainException ex = assertThrows(DomainException.class,
                () -> Match.record(new RosterId("r-101"), "   ", true, 5, validPerformance()));
            assertEquals("INVALID_MAP_NAME", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN roundMargin below 1 WHEN recording Match THEN throws INVALID_ROUND_MARGIN")
        void shouldRejectRoundMarginBelowMin() {
            DomainException ex = assertThrows(DomainException.class,
                () -> Match.record(new RosterId("r-101"), "Ascent", true, 0, validPerformance()));
            assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN roundMargin above 13 WHEN recording Match THEN throws INVALID_ROUND_MARGIN")
        void shouldValidateRoundMarginRange() {
            DomainException ex = assertThrows(DomainException.class,
                () -> Match.record(new RosterId("r-101"), "Ascent", true, 14, validPerformance()));
            assertEquals("INVALID_ROUND_MARGIN", ex.getCode());
        }
    }

    @Nested
    @DisplayName("PlayerPerformance & ID Value Objects")
    class ValueObjectTests {

        @Test
        @DisplayName("GIVEN negative stats WHEN creating PlayerPerformance THEN throws INVALID_MATCH_STATS")
        void shouldRejectNegativeMatchStats() {
            DomainException ex = assertThrows(DomainException.class,
                () -> new PlayerPerformance(new PlayerId("p-001"), -1, 10, 5, 250, false, 15, "MAINTAINED"));
            assertEquals("INVALID_MATCH_STATS", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN deaths exceeding 24 WHEN creating PlayerPerformance THEN throws IMPOSSIBLE_MATCH_STATS")
        void shouldRejectDeathsAboveRegulationLimit() {
            DomainException ex = assertThrows(DomainException.class,
                () -> new PlayerPerformance(new PlayerId("p-001"), 10, 25, 3, 200, false, -15, "DEMOTED"));
            assertEquals("IMPOSSIBLE_MATCH_STATS", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN blank tierStatus WHEN creating PlayerPerformance THEN throws INVALID_TIER_STATUS")
        void shouldRejectBlankTierStatus() {
            DomainException ex = assertThrows(DomainException.class,
                () -> new PlayerPerformance(new PlayerId("p-001"), 10, 10, 3, 200, false, 15, "  "));
            assertEquals("INVALID_TIER_STATUS", ex.getCode());
        }

        @Test
        @DisplayName("GIVEN boundary values WHEN creating PlayerPerformance THEN trims tierStatus")
        void shouldAcceptBoundaryValues() {
            var perf = new PlayerPerformance(new PlayerId("p-001"), 0, 24, 0, 0, true, -20, "  DEMOTED ");
            assertEquals("DEMOTED", perf.tierStatus());
            assertEquals(24, perf.deaths());
        }

        @Test
        @DisplayName("GIVEN blank IDs WHEN creating Value Objects THEN throws domain validation errors and trims valid IDs")
        void shouldValidateIdentifiers() {
            assertEquals("INVALID_MATCH_ID",
                assertThrows(DomainException.class, () -> new MatchId(" ")).getCode());
            assertEquals("INVALID_ROSTER_ID",
                assertThrows(DomainException.class, () -> new RosterId(null)).getCode());
            assertEquals("INVALID_PLAYER_ID",
                assertThrows(DomainException.class, () -> new PlayerId("")).getCode());

            assertEquals("r-101", new RosterId(" r-101 ").value());
            assertEquals("p-001", new PlayerId(" p-001 ").value());
            assertEquals(MatchResult.WIN, MatchResult.fromWin(true));
            assertEquals(MatchResult.LOSS, MatchResult.fromWin(false));
        }
    }
}
