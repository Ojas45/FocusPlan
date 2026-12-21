package com.focusplan.progress;

/**
 * Level n starts at 50·n·(n−1) XP: level 2 at 100, 3 at 300, 4 at 600, 5 at 1,000, 10 at 4,500. Each level takes
 * 100 XP more than the last, so early levels come quickly and later ones mean steady work.
 */
public final class Levels {

    private Levels() {}

    public static int levelFor(int xp) {
        int level = 1;
        while (xpForLevel(level + 1) <= xp) {
            level++;
        }
        return level;
    }

    /** XP at which {@code level} starts. */
    public static int xpForLevel(int level) {
        return 50 * level * (level - 1);
    }
}
