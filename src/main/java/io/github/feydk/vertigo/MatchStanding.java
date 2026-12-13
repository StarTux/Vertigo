package io.github.feydk.vertigo;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

record MatchStanding(UUID uuid, String name, int score, int rank) {
    // Active players arrive in descending score order. Ties share one rank.
    static List<MatchStanding> rankPlayers(final List<VertigoPlayer> active, final boolean event) {
        final List<MatchStanding> result = new ArrayList<>();
        int rank = 0;
        int previousScore = -1;
        for (final VertigoPlayer player : active) {
            // Only a completed landing can award points, including a ring followed by a splat.
            if (event && player.score <= 0) continue;
            if (player.score != previousScore) {
                rank += 1;
                previousScore = player.score;
            }
            result.add(new MatchStanding(player.uuid, player.name, player.score, rank));
        }
        return result;
    }

    boolean winner() {
        return rank == 1;
    }

    int eventPoints() {
        return Math.max(1, 10 - 3 * (rank - 1));
    }

    int money() {
        return winner() ? 10_000 : 1000;
    }
}
