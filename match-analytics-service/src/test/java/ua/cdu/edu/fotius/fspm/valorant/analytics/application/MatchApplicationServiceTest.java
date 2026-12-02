package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import ua.cdu.edu.fotius.fspm.valorant.analytics.application.MatchApplicationService.SubmitMatchCommand;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchResult;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence.MatchRepository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Unit Tests: MatchApplicationService")
class MatchApplicationServiceTest {

    private static final String TOKEN = "Bearer jwt-token-for-ProGamer#EUW";

    private MatchRepository matchRepository;
    private RankCalculatorClient rankClient;
    private RosterServiceClient rosterClient;
    private MatchApplicationService service;

    @BeforeEach
    void setUp() {
        matchRepository = Mockito.mock(MatchRepository.class);
        rankClient = Mockito.mock(RankCalculatorClient.class);
        rosterClient = Mockito.mock(RosterServiceClient.class);
        service = new MatchApplicationService(matchRepository, rankClient, rosterClient);
    }

    private static SubmitMatchCommand validCommand() {
        return new SubmitMatchCommand(
            new RosterId("r-101"),
            new PlayerId("p-001"),
            "Ascent",
            true,
            5,
            22,
            12,
            5,
            310,
            false
        );
    }

    private static RosterServiceClient.RosterResponse rosterWithStatus(String status) {
        return new RosterServiceClient.RosterResponse("r-101", "p-001", "Ascent", status, List.of(), null);
    }

    @Test
    @DisplayName("GIVEN LOCKED roster WHEN submitMatch THEN calculates rating, archives roster first, and persists match")
    void shouldOrchestrateMatchSubmissionInOrder() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(25, "PROMOTED"));

        Match recorded = service.submitMatch(validCommand(), TOKEN);

        assertNotNull(recorded.getId());
        assertEquals("r-101", recorded.getRosterId().value());
        assertEquals("Ascent", recorded.getMapName());
        assertEquals(MatchResult.WIN, recorded.getResult());
        assertEquals(25, recorded.getPerformance().deltaRR());
        assertEquals("PROMOTED", recorded.getPerformance().tierStatus());

        InOrder inOrder = inOrder(rosterClient, rankClient, matchRepository);
        inOrder.verify(rosterClient).getRoster("r-101", TOKEN);
        inOrder.verify(rankClient).calculateRating(any());
        inOrder.verify(rosterClient).archiveRoster("r-101", TOKEN);
        inOrder.verify(matchRepository).save(any(Match.class));
        verify(rosterClient, never()).unarchiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN ARCHIVED roster WHEN submitMatch THEN throws ROSTER_ALREADY_ARCHIVED without side effects")
    void shouldRejectAlreadyArchivedRoster() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("ARCHIVED"));

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_ALREADY_ARCHIVED", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
        verify(rosterClient, never()).archiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN DRAFT roster WHEN submitMatch THEN throws ROSTER_NOT_LOCKED without side effects")
    void shouldRejectDraftRoster() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("DRAFT"));

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_NOT_LOCKED", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
        verify(rosterClient, never()).archiveRoster(anyString(), anyString());
    }

    @Test
    @DisplayName("GIVEN missing roster (404) WHEN submitMatch THEN throws ROSTER_NOT_FOUND")
    void shouldMapRosterNotFound() {
        when(rosterClient.getRoster("r-101", TOKEN))
            .thenThrow(new HttpClientResponseException("Not found", HttpResponse.status(HttpStatus.NOT_FOUND)));

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_NOT_FOUND", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN roster client failure WHEN submitMatch THEN throws ROSTER_VERIFICATION_FAILED")
    void shouldMapRosterVerificationFailure() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenThrow(new RuntimeException("Connection refused"));

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_VERIFICATION_FAILED", ex.getCode());
        verifyNoInteractions(rankClient, matchRepository);
    }

    @Test
    @DisplayName("GIVEN 409 conflict on archive WHEN submitMatch THEN throws ROSTER_ALREADY_ARCHIVED and skips DB save")
    void shouldHandleArchiveConflict() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        doThrow(new HttpClientResponseException("Conflict", HttpResponse.status(HttpStatus.CONFLICT)))
            .when(rosterClient).archiveRoster("r-101", TOKEN);

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_ALREADY_ARCHIVED", ex.getCode());
        verifyNoInteractions(matchRepository);
    }

    @Test
    @DisplayName("GIVEN non-409 failure on archive WHEN submitMatch THEN throws ROSTER_ARCHIVE_FAILED and skips DB save")
    void shouldHandleArchiveFailure() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        doThrow(new HttpClientResponseException("Server error", HttpResponse.status(HttpStatus.INTERNAL_SERVER_ERROR)))
            .when(rosterClient).archiveRoster("r-101", TOKEN);

        DomainException ex = assertThrows(DomainException.class, () -> service.submitMatch(validCommand(), TOKEN));

        assertEquals("ROSTER_ARCHIVE_FAILED", ex.getCode());
        verifyNoInteractions(matchRepository);
    }

    @Test
    @DisplayName("GIVEN DB save fails after archiving WHEN submitMatch THEN compensates by unarchiving roster and throws MatchPersistenceException")
    void shouldCompensateWithUnarchiveWhenPersistenceFails() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        doThrow(new RuntimeException("DB connection lost")).when(matchRepository).save(any(Match.class));

        assertThrows(MatchPersistenceException.class, () -> service.submitMatch(validCommand(), TOKEN));

        verify(rosterClient).archiveRoster("r-101", TOKEN);
        verify(rosterClient).unarchiveRoster("r-101", TOKEN);
    }

    @Test
    @DisplayName("GIVEN DB save and compensation both fail WHEN submitMatch THEN still throws MatchPersistenceException")
    void shouldStillThrowPersistenceExceptionIfCompensationFails() {
        when(rosterClient.getRoster("r-101", TOKEN)).thenReturn(rosterWithStatus("LOCKED"));
        when(rankClient.calculateRating(any()))
            .thenReturn(new RankCalculatorClient.RankCalculationResponse(20, "MAINTAINED"));
        doThrow(new RuntimeException("DB connection lost")).when(matchRepository).save(any(Match.class));
        doThrow(new RuntimeException("Roster service down")).when(rosterClient).unarchiveRoster("r-101", TOKEN);

        assertThrows(MatchPersistenceException.class, () -> service.submitMatch(validCommand(), TOKEN));

        verify(rosterClient).unarchiveRoster("r-101", TOKEN);
    }

    @Test
    @DisplayName("GIVEN playerId WHEN getMatchHistory THEN delegates to MatchRepository")
    void shouldReturnMatchHistoryFromRepository() {
        var expected = List.of(new MatchHistoryEntry("m-1", "Ascent", "WIN", 25, "PROMOTED"));
        var playerId = new PlayerId("p-001");
        when(matchRepository.findHistoryByPlayerId(playerId)).thenReturn(expected);

        List<MatchHistoryEntry> actual = service.getMatchHistory(playerId);

        assertEquals(expected, actual);
        verify(matchRepository).findHistoryByPlayerId(playerId);
    }
}
