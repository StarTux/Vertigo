package io.github.feydk.vertigo;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class JumpScoreTest {
    @Test
    public void landingPoints() {
        assertEquals(2, new JumpScore(0, 0, false, 0).total());
        assertEquals(3, new JumpScore(0, 1, false, 0).total());
        assertEquals(7, new JumpScore(2, 1, false, 0).total());
        assertEquals(12, new JumpScore(3, 4, false, 0).total());
        assertEquals(14, new JumpScore(4, 0, false, 0).total());
        assertEquals(18, new JumpScore(4, 4, false, 0).total());
        assertEquals(24, new JumpScore(4, 4, true, 0).total());
        assertEquals(0, JumpScore.splat(false));
        assertEquals(2, JumpScore.splat(true));
    }

    @Test
    public void goldenBlock() {
        assertEquals(0, JumpScore.goldenBlockBonus(0, 0, 0));
        assertEquals(0, JumpScore.goldenBlockBonus(1, 1, 0));
        assertEquals(0, JumpScore.goldenBlockBonus(0, 0, -2));
        for (final int sign : new int[] {-1, 1}) {
            assertEquals(4, JumpScore.goldenBlockBonus(sign, 0, 0));
            assertEquals(4, JumpScore.goldenBlockBonus(0, 0, sign));
            assertEquals(2, JumpScore.goldenBlockBonus(sign, 0, 1));
            assertEquals(2, JumpScore.goldenBlockBonus(sign, 0, -1));
        }
        assertEquals(28, new JumpScore(4, 4, true, 4).total());
    }
}
