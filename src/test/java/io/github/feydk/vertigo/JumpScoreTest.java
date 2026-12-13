package io.github.feydk.vertigo;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class JumpScoreTest {
    @Test
    public void landingPoints() {
        assertEquals(2, new JumpScore(0, 0, false).total());
        assertEquals(3, new JumpScore(0, 1, false).total());
        assertEquals(7, new JumpScore(2, 1, false).total());
        assertEquals(12, new JumpScore(3, 4, false).total());
        assertEquals(14, new JumpScore(4, 0, false).total());
        assertEquals(18, new JumpScore(4, 4, false).total());
        assertEquals(24, new JumpScore(4, 4, true).total());
        assertEquals(0, JumpScore.splat(false));
        assertEquals(2, JumpScore.splat(true));
    }
}
