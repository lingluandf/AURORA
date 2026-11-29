package com.aurora.lsp;

/**
 * Listening curves in dB, one value per equalizer band.
 *
 * <p>Bands are 80 / 200 / 500 / 1.5k / 4k / 10k Hz, matching {@link AudioEq#BAND_HZ}. The table is
 * a listening starting point to be checked on real hardware, not a target measured off one:
 *
 * <ol>
 *   <li><b>Bass weight is split, not stacked.</b> Asking 80 Hz for +8…+10 dB used to cross the
 *       engine's +6 dB ceiling, which pulled the whole curve down and made every other band quieter.
 *       These curves keep the loudest request low and give part of the weight to 200 Hz instead.
 *   <li><b>The muddy range is cut, not lifted.</b> 150–600 Hz is where a phone speaker turns to
 *       mush; each preset that wants punch takes −0.5 to −1.5 dB out of 500 Hz rather than adding
 *       gain to the low midrange.
 *   <li><b>Each preset owns a shape.</b> Punch, vocal and night are separated by where their tilt
 *       sits, so switching between them is audible rather than academic.
 * </ol>
 *
 * <p>The table was trimmed from nine entries to the five that actually differ on a phone speaker:
 * natural / burmester / cinema / bright overlapped harman, punch and vocal too closely to justify
 * a choice. Keys, order and display names stay stable for the survivors; the removed keys are
 * migrated to their closest survivor by {@link #migrate(String)}, so stored selections, per-app
 * assignments and Bluetooth choices keep working.
 */
public final class Presets {

    public static final String[] KEYS = {
            "flat", "harman", "punch", "vocal", "pop", "neutral", "night"
    };
    public static final String[] NAMES = {
            "原厂平直", "哈曼卡顿", "现场低频", "人声清晰", "流行氛围", "中性监听", "夜间柔化"
    };
    public static final String[] NOTES = {
            "六段预设增益归零。",
            "低频饱满，人声保留清晰度。",
            "鼓点更扎实，压低低中频的闷感。",
            "人声更近，伴奏低频稍退。",
            "两头抬、中间收的 V 型，主流流行口味。",
            "少修饰、略提人声，偏监听/发烧友口味。",
            "收一点高频，小音量时更柔和。"
    };

    /** dB per band, aligned with {@link AudioEq#BAND_HZ}. */
    private static final float[][] CURVES = {
            // 80     200    500    1.5k   4k     10k
            {0f, 0f, 0f, 0f, 0f, 0f},
            {2.5f, 1.5f, -1f, 0.5f, 1.5f, 0.5f},
            {3f, 3.5f, -1.5f, 0f, 0f, -1f},
            {-2.5f, -1.5f, 0f, 3f, 1.5f, -1f},
            {1.5f, 3.5f, -1.5f, 0.5f, 1.5f, 2.5f},
            {0f, 1f, -0.5f, 1f, 0.5f, 0f},
            {0.5f, 0f, 0f, -1f, -2.5f, -4f}
    };

    /** Removed keys and the surviving curve closest to the shape they used to carry. */
    private static final String[][] LEGACY = {
            {"natural", "flat"},
            {"burmester", "harman"},
            {"cinema", "punch"},
            {"bright", "vocal"}
    };

    private Presets() {
    }

    /** Maps a key removed by the trim to its closest survivor; leaves everything else untouched. */
    public static String migrate(String key) {
        if (key == null) return null;
        for (String[] pair : LEGACY) if (pair[0].equals(key)) return pair[1];
        return key;
    }

    public static int indexOf(String key) {
        if (key == null) return 0;
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return 0;
    }

    /**
     * Whether the key names a preset that exists.
     *
     * <p>{@link #indexOf} answers 0 for anything it does not know, which is the safe value for a
     * lookup but indistinguishable from a genuine "flat". Callers that want to tell a typo from a
     * real choice ask this instead.
     */
    public static boolean hasKey(String key) {
        if (key == null) return false;
        for (String candidate : KEYS) if (candidate.equals(key)) return true;
        return false;
    }

    public static float[] curve(int index) {
        int safe = Math.max(0, Math.min(CURVES.length - 1, index));
        return CURVES[safe];
    }
}