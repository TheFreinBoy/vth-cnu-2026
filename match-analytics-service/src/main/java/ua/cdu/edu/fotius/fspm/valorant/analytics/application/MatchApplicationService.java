package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

import io.micronaut.http.client.exceptions.HttpClientResponseException;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.exception.DomainException;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.Match;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.MatchHistoryEntry;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.PlayerPerformance;
import ua.cdu.edu.fotius.fspm.valorant.analytics.domain.model.RosterId;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RankCalculatorClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.client.RosterServiceClient;
import ua.cdu.edu.fotius.fspm.valorant.analytics.infrastructure.persistence.MatchRepository;

import java.util.List;

@Singleton
public class MatchApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchApplicationService.class);

    public record SubmitMatchCommand(
            RosterId rosterId,
            PlayerId playerId,
            String mapName,
            boolean isWin,
            int roundMargin,
            int kills,
            int deaths,
            int assists,
            int combatScore,
            boolean isAfk
    ) {}

    private final MatchRepository matchRepository;
    private final RankCalculatorClient rankClient;
    private final RosterServiceClient rosterClient;

    @Inject
    public MatchApplicationService(MatchRepository matchRepository,
                                   RankCalculatorClient rankClient,
                                   RosterServiceClient rosterClient) {
        this.matchRepository = matchRepository;
        this.rankClient = rankClient;
        this.rosterClient = rosterClient;
    }

    public Match submitMatch(SubmitMatchCommand command, String bearerToken) {
        RosterId rosterId = command.rosterId();

        // 1. Fail-fast verification that roster exists and is LOCKED
        String rosterStatus = fetchRosterStatus(rosterId, bearerToken);
        Match.ensureRosterReadyForSubmission(rosterId, rosterStatus);

        // 2. Calculate rating via stateless Rank Calculator service
        var rankRes = rankClient.calculateRating(new RankCalculatorClient.RankCalculationRequest(
            command.isWin(), command.roundMargin(), command.kills(),
            command.deaths(), command.assists(), command.combatScore(), command.isAfk()
        ));
        log.info("Rank calculated for roster {}: deltaRR={}, tierStatus={}",
            rosterId.value(), rankRes.deltaRR(), rankRes.tierStatus());

        // 3. Construct domain aggregate (validates invariants)
        var performance = new PlayerPerformance(
            command.playerId(),
            command.kills(),
            command.deaths(),
            command.assists(),
            command.combatScore(),
            command.isAfk(),
            rankRes.deltaRR(),
            rankRes.tierStatus()
        );
        Match match = Match.record(
            rosterId,
            command.mapName(),
            command.isWin(),
            command.roundMargin(),
            performance
        );

        // 4. Archive roster first; if archiving fails, nothing is persisted
        archiveRoster(rosterId, bearerToken);

        // 5. Persist match; compensate by unarchiving roster if DB write fails
        try {
            matchRepository.save(match);
        } catch (Exception e) {
            compensateUnarchive(rosterId, bearerToken);
            throw new MatchPersistenceException("Failed to persist match: " + e.getMessage(), e);
        }

        log.info("Match recorded: matchId={}, rosterId={}", match.getId().value(), rosterId.value());
        return match;
    }

    public List<MatchHistoryEntry> getMatchHistory(PlayerId playerId) {
        return matchRepository.findHistoryByPlayerId(playerId);
    }

    private String fetchRosterStatus(RosterId rosterId, String bearerToken) {
        try {
            return rosterClient.getRoster(rosterId.value(), bearerToken).status();
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 404) {
                throw new DomainException("ROSTER_NOT_FOUND", "Roster not found for roster " + rosterId.value());
            }
            throw new DomainException(
                "ROSTER_VERIFICATION_FAILED",
                "Could not verify roster status for roster " + rosterId.value() + ": " + e.getMessage()
            );
        } catch (Exception e) {
            throw new DomainException(
                "ROSTER_VERIFICATION_FAILED",
                "Could not verify roster status for roster " + rosterId.value() + ": " + e.getMessage()
            );
        }
    }

    private void archiveRoster(RosterId rosterId, String bearerToken) {
        try {
            rosterClient.archiveRoster(rosterId.value(), bearerToken);
            log.info("Roster {} archived", rosterId.value());
        } catch (HttpClientResponseException e) {
            if (e.getStatus().getCode() == 409) {
                log.warn("Roster {} already archived (409), client inconsistent", rosterId.value());
                throw new DomainException(
                    "ROSTER_ALREADY_ARCHIVED",
                    "Match already submitted for roster " + rosterId.value()
                );
            }
            log.warn("Failed to archive roster {}: {}", rosterId.value(), e.getMessage());
            throw new DomainException(
                "ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId.value() + ": " + e.getMessage()
            );
        } catch (Exception e) {
            log.warn("Failed to archive roster {}: {}", rosterId.value(), e.getMessage());
            throw new DomainException(
                "ROSTER_ARCHIVE_FAILED",
                "Failed to archive roster " + rosterId.value() + ": " + e.getMessage()
            );
        }
    }

    private void compensateUnarchive(RosterId rosterId, String bearerToken) {
        try {
            rosterClient.unarchiveRoster(rosterId.value(), bearerToken);
            log.info("Compensated: roster {} unarchived", rosterId.value());
        } catch (Exception ignored) {
            log.warn("Compensation failed for roster {}: {}", rosterId.value(), ignored.getMessage());
        }
    }
}
