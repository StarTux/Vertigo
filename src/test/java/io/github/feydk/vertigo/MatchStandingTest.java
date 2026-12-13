package io.github.feydk.vertigo;

import java.util.List;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class MatchStandingTest {
    private static VertigoPlayer player(final int score) {
        final VertigoPlayer player = new VertigoPlayer(null, UUID.randomUUID(), "Player");
        player.score = score;
        return player;
    }

    @Test
    public void tiedRanks() {
        final List<VertigoPlayer> players = List.of(player(8), player(8), player(6), player(4), player(4), player(3), player(1), player(0));
        final List<MatchStanding> standings = MatchStanding.rankPlayers(players, true);
        assertEquals(List.of(1, 1, 2, 3, 3, 4, 5), standings.stream().map(MatchStanding::rank).toList());
        assertEquals(List.of(10, 10, 7, 4, 4, 1, 1), standings.stream().map(MatchStanding::eventPoints).toList());
        assertEquals(List.of(10_000, 10_000, 1000, 1000, 1000, 1000, 1000), standings.stream().map(MatchStanding::money).toList());
        assertEquals(List.of(players.get(0).uuid, players.get(1).uuid),
                     standings.stream().filter(MatchStanding::winner).map(MatchStanding::uuid).toList());
    }

    @Test
    public void noEventScorers() {
        assertTrue(MatchStanding.rankPlayers(List.of(), true).isEmpty());
        assertTrue(MatchStanding.rankPlayers(List.of(player(0), player(0)), true).isEmpty());
    }

    @Test
    public void regularLastPlayerWins() {
        final List<MatchStanding> standings = MatchStanding.rankPlayers(List.of(player(0)), false);
        assertTrue(standings.getFirst().winner());
    }
}
