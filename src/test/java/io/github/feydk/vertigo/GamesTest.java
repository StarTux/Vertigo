package io.github.feydk.vertigo;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class GamesTest {
    @Test
    public void splitGroups() {
        assertTrue(Games.splitGroups(List.of()).isEmpty());
        assertEquals(List.of(4, 3), Games.splitGroups(List.of(1, 2, 3, 4, 5, 6, 7)).stream().map(List::size).toList());
        for (int count = 2; count <= 100; count += 1) {
            final List<Integer> players = IntStream.range(0, count).boxed().toList();
            final List<List<Integer>> groups = Games.splitGroups(players);
            assertEquals(players, groups.stream().flatMap(List::stream).sorted().toList());
            final int largest = groups.getFirst().size();
            assertTrue(largest <= 5);
            for (final List<Integer> group : groups) {
                assertTrue(group.size() >= 2 && group.size() >= largest - 1);
            }
        }
    }
}
