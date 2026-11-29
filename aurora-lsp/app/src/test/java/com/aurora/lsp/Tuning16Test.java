package com.aurora.lsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.media.AudioDeviceInfo;

import org.junit.Test;

/**
 * Regression cover for the 1.6.0 tuning trial.
 *
 * <p>Three things are locked here, because each one has already gone wrong once in this project:
 * the preset table drifting away from the band count, a curve that asks for more than the engine's
 * ceiling and drags every other band down with it, and the equal-loudness lift being applied on
 * routes whose speakers were never measured.
 */
public class Tuning16Test {

    private static final int[] VOLUMES = {20, 50, 80, 100};
    private static final int[] STRENGTHS = {0, 50, 100};

    private static AuroraEngine.SessionInfo route(int deviceType) {
        return new AuroraEngine.SessionInfo(1, -1, deviceType, null);
    }

    private static AuroraEngine.Config config(float[] curve, int strength) {
        AuroraEngine.Config c = new AuroraEngine.Config();
        c.enabled = true;
        c.userCurve = curve;
        c.strength = strength;
        return c;
    }

    /** The exponent the engine uses; kept here so the expectations do not hard-code magic numbers. */
    private static float loudnessAmount(int volumePercent) {
        float depth = (80f - volumePercent) / 80f;
        return (float) Math.pow(depth, 1.15);
    }

    @Test
    public void keysAndNamesAreStable() {
        String[] expected = {"flat", "harman", "punch", "vocal", "pop", "neutral", "night"};
        assertEquals("preset keys are referenced by stored settings and community posts",
                expected.length, Presets.KEYS.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals("key " + i + " must not move", expected[i], Presets.KEYS[i]);
        }
        assertEquals("every key needs a display name", Presets.KEYS.length, Presets.NAMES.length);
        assertEquals("every key needs a list note", Presets.KEYS.length, Presets.NOTES.length);
    }

    @Test
    public void removedKeysMigrateToTheirClosestSurvivor() {
        assertEquals("flat", Presets.migrate("natural"));
        assertEquals("harman", Presets.migrate("burmester"));
        assertEquals("punch", Presets.migrate("cinema"));
        assertEquals("vocal", Presets.migrate("bright"));
        assertEquals("harman", Presets.migrate("harman"));
        assertEquals(null, Presets.migrate(null));
        assertTrue("every survivor keeps its own key", Presets.hasKey("night"));
    }

    @Test
    public void everyCurveMatchesTheBandCount() {
        for (int index = 0; index < Presets.KEYS.length; index++) {
            float[] curve = Presets.curve(index);
            assertEquals("curve " + Presets.KEYS[index] + " must have one value per band",
                    AudioEq.BANDS, curve.length);
            for (int band = 0; band < curve.length; band++) {
                assertTrue("curve " + Presets.KEYS[index] + " band " + band + " must be finite",
                        Float.isFinite(curve[band]));
                assertTrue("a preset must never ask past the band ceiling",
                        Math.abs(curve[band]) <= 6f);
            }
        }
    }

    @Test
    public void flatIsZeroOnEveryBand() {
        float[] flat = Presets.curve(Presets.indexOf("flat"));
        for (int band = 0; band < flat.length; band++) {
            assertEquals("flat band " + band, 0f, flat[band], 0.0001f);
        }
    }

    @Test
    public void curvesKeepTheirDesignShape() {
        // Each preset is separated by where its tilt sits. These four anchors fail if the table is
        // transcribed with two rows swapped or a sign flipped.
        float[] punch = Presets.curve(Presets.indexOf("punch"));
        assertTrue("punch splits bass weight up to 200 Hz instead of stacking it at 80",
                punch[1] >= punch[0] && punch[0] > 0f);
        assertEquals("punch cuts the muddy band", -1.5f, punch[2], 0.001f);

        float[] vocal = Presets.curve(Presets.indexOf("vocal"));
        assertTrue("vocal pulls the bass back", vocal[0] < 0f && vocal[1] < 0f);
        assertTrue("vocal lifts presence", vocal[3] > 2f);

        float[] night = Presets.curve(Presets.indexOf("night"));
        assertTrue("night only trims the top", night[5] < night[4] && night[4] < 0f);

        // 研究依据：主流听众偏爱微笑曲线（低频与高频两头抬、中间收），发烧友偏爱更中性。
        float[] pop = Presets.curve(Presets.indexOf("pop"));
        assertTrue("pop lifts bass above 80 Hz and dips the mud", pop[1] > pop[2] && pop[1] > 2f);
        assertTrue("pop lifts the top octave above the mid", pop[5] > pop[3] && pop[5] > 1.5f);

        float[] neutral = Presets.curve(Presets.indexOf("neutral"));
        for (float value : neutral) {
            assertTrue("neutral stays within a gentle ±1.5 dB", Math.abs(value) <= 1.5f);
        }
        assertTrue("neutral keeps a touch of warmth over the mud", neutral[1] > neutral[2]);
    }

    @Test
    public void buildGainsStaysInsideTheCeiling() {
        int speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
        int unknown = -1;
        for (int index = 0; index < Presets.KEYS.length; index++) {
            float[] curve = Presets.curve(index).clone();
            for (int volume : VOLUMES) {
                for (int strength : STRENGTHS) {
                    for (int device : new int[]{speaker, unknown}) {
                        float[] out = AuroraEngine.buildGains(config(curve, strength), route(device), volume);
                        for (int band = 0; band < out.length; band++) {
                            String where = Presets.KEYS[index] + " vol " + volume
                                    + " strength " + strength + " device " + device + " band " + band;
                            assertTrue(where + " must be finite", Float.isFinite(out[band]));
                            assertTrue(where + " must sit at or below +6 dB, was " + out[band],
                                    out[band] <= 6.0001f);
                            assertTrue(where + " must sit at or above the floor",
                                    out[band] >= -AudioEq.MAX_DB - 0.0001f);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void speakerCompensationIsGentlerThanTheGenericOne() {
        float[] flat = Presets.curve(Presets.indexOf("flat")).clone();
        AuroraEngine.Config c = config(flat, 100);

        float[] onSpeaker = AuroraEngine.buildGains(c, route(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), 30);
        float[] onUnknown = AuroraEngine.buildGains(c, route(-1), 30);

        float amount = loudnessAmount(30);
        assertEquals("a confirmed speaker takes the 3 dB cap, not the 8 dB one",
                3f * amount, onSpeaker[0], 0.01f);
        assertEquals("an unknown route keeps the generic cap",
                8f * amount, onUnknown[0], 0.01f);
        assertTrue("the speaker lift must be the gentler one", onSpeaker[0] < onUnknown[0]);
        assertEquals("the upper bands follow the speaker cap set",
                0.5f * amount, onSpeaker[4], 0.01f);
    }

    @Test
    public void noCompensationFromEightyPercentUp() {
        float[] flat = Presets.curve(Presets.indexOf("flat")).clone();
        for (int volume : new int[]{80, 100}) {
            float[] out = AuroraEngine.buildGains(
                    config(flat, 100), route(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), volume);
            for (int band = 0; band < out.length; band++) {
                assertEquals("no equal-loudness lift at volume " + volume + " band " + band,
                        0f, out[band], 0.0001f);
            }
        }
    }

    @Test
    public void otherRoutesIgnoringTheSpeakerCaps() {
        float[] flat = Presets.curve(Presets.indexOf("flat")).clone();
        float amount = loudnessAmount(30);
        AuroraEngine.Config c = config(flat, 100);

        // Bluetooth keeps the generic caps and its own -2 dB low trim, unchanged by this trial.
        float[] bt = AuroraEngine.buildGains(c, route(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP), 30);
        assertEquals("bluetooth keeps the generic lift plus its route trim",
                8f * amount - 2f, bt[0], 0.01f);

        // Wired keeps the generic caps and trims 80 Hz by 3 dB.
        float[] wired = AuroraEngine.buildGains(c, route(AudioDeviceInfo.TYPE_WIRED_HEADPHONES), 30);
        assertEquals("wired keeps the generic lift plus its route trim",
                8f * amount - 3f, wired[0], 0.01f);
    }
}