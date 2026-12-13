package io.github.feydk.vertigo;

record JumpScore(int adjacent, int diagonal, boolean ring, int goldenBlock) {
    static final int SPLASH = 2;
    static final int RING = 6;
    static final int BULLSEYE = 4;

    static int goldenBlockBonus(final int dx, final int dy, final int dz) {
        if (dy != 0 || Math.max(Math.abs(dx), Math.abs(dz)) != 1) return 0;
        return dx == 0 || dz == 0 ? 4 : 2;
    }

    static int splat(final boolean passedRing) {
        return passedRing ? 2 : 0;
    }

    boolean bullseye() {
        return adjacent == 4;
    }

    int adjacentPoints() {
        return 2 * adjacent;
    }

    int total() {
        return SPLASH + goldenBlock + adjacentPoints() + diagonal + (ring ? RING : 0) + (bullseye() ? BULLSEYE : 0);
    }
}
