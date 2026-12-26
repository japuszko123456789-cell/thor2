package com.thormod.deadpool;

/** What a lethal hit does to a Deadpool-powered player, and which parts have to grow back. */
public enum Injury {
    NONE(0, false, 1.0F, "none"),
    BROKEN_LEGS(Parts.RIGHT_LEG | Parts.LEFT_LEG, true, 0.6F, "legs"),
    HALVED(Parts.RIGHT_LEG | Parts.LEFT_LEG, true, 0.55F, "lower_half"),      // iron golem
    ZOMBIE_BITE(Parts.LEFT_ARM, false, 0.85F, "left_arm"),
    SHOT_LEG(Parts.RIGHT_LEG, false, 0.4F, "right_leg"),                      // skeleton
    VENOM_LEG(Parts.LEFT_LEG, false, 0.4F, "left_leg"),                       // spider
    BLOWN_APART(Parts.ARMS | Parts.LEGS, true, 0.2F, "limbs"),                // creeper, explosions
    HEADLESS(Parts.HEAD, false, 0.5F, "head"),                                // enderman
    MELTED(Parts.RIGHT_LEG | Parts.LEFT_LEG, true, 0.35F, "legs"),            // witch
    CHOPPED_ARM(Parts.RIGHT_ARM, false, 0.85F, "right_arm"),                  // vindicator
    BOTH_ARMS(Parts.ARMS, false, 0.85F, "arms"),                              // piglin brute
    WITHERED_SIDE(Parts.LEFT_ARM | Parts.LEFT_LEG, true, 0.4F, "left_side"),  // wither skeleton
    FLATTENED(0, false, 0.15F, "body"),                                       // ravager
    KNOCKED_OUT(0, true, 0.15F, "wounds");                                    // anything else

    public static final class Parts {
        public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
        public static final int ARMS = RIGHT_ARM | LEFT_ARM;
        public static final int LEGS = RIGHT_LEG | LEFT_LEG;
    }

    public final int parts;
    public final boolean crawls;
    public final float moveSpeed;
    public final String key;

    Injury(int parts, boolean crawls, float moveSpeed, String key) {
        this.parts = parts;
        this.crawls = crawls;
        this.moveSpeed = moveSpeed;
        this.key = key;
    }

    public boolean lost(int part) {
        return (parts & part) != 0;
    }

    /** Both arms gone, head gone or squashed: no attacking or using items. */
    public boolean helpless() {
        return (parts & Parts.ARMS) == Parts.ARMS || this == FLATTENED || this == KNOCKED_OUT;
    }

    public static Injury byOrdinal(int i) {
        return i >= 0 && i < values().length ? values()[i] : NONE;
    }

    /** 0 while the stump is fresh, then grows smoothly to 1. */
    public static float growth(float progress) {
        float t = Math.max(0, Math.min(1, (progress - 0.15F) / 0.85F));
        return t * t * (3 - 2 * t) * 0.35F + t * 0.65F;
    }
}
