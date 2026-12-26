package com.thormod.combat;

/** Ability state. The server owns it and clients only mirror it. */
public enum Phase {
    NONE, CHARGE, LAUNCH, HOVER, DIVE, LANDING;

    public static final int LAUNCH_TICKS = 30;
    /** Hammer whirl before take-off. */
    public static final int WHIRL_TICKS = 10;
    public static final int LANDING_TICKS = 28;
    /** Ticks of hovering before the hammer starts pulling forward. */
    public static final int CRUISE_DELAY = 12;

    public boolean airborne() {
        return this == LAUNCH || this == HOVER || this == DIVE;
    }
}
