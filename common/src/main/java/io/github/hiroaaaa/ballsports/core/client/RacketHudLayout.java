package io.github.hiroaaaa.ballsports.core.client;

/** Coordinates in scaled GUI pixels. The match banner and vanilla notifications share a top safe area. */
public final class RacketHudLayout {
    public static final int ACTION_BAR_Y = 37;
    public static final int HELD_ITEM_Y = 50;

    private RacketHudLayout() {}

    public static int textOffset(int height, boolean actionBar, boolean survival) {
        // Keep vanilla notifications below the match banner and above the center crosshair.
        int vanillaY = actionBar ? 72 : (survival ? 59 : 45);
        int targetY = actionBar ? ACTION_BAR_Y : HELD_ITEM_Y;
        return targetY + vanillaY - height;
    }

    /** Stack from the bottom up, skipping the crosshair when the next row no longer fits below it. */
    static int hintY(int height, int preferred) {
        int center = height / 2;
        return preferred >= center + 12 ? preferred : Math.min(preferred, center - 20);
    }

    static int staminaY(int height, boolean hasArmor, boolean focused) {
        return height - (focused ? 10 : hasArmor ? 60 : 50);
    }

    static int bottomAnchor(int height, boolean hasArmor, boolean stamina, boolean focused) {
        // Slider labels end at the anchor. Allow a label, track and margin below them.
        return staminaY(height, hasArmor, focused) + (stamina ? -14 : 4);
    }
}
