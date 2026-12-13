package io.github.feydk.vertigo;

record JumpScore(int adjacent, int diagonal, boolean ring) {
    static final int SPLASH = 2;
    static final int RING = 6;
    static final int BULLSEYE = 4;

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
        return SPLASH + adjacentPoints() + diagonal + (ring ? RING : 0) + (bullseye() ? BULLSEYE : 0);
    }
}
