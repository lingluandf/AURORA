package com.aurora.lsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Guards the pack-driven knobs added for the 17 Pro pack: loudness caps, preamp ceiling,
 * low-mid dynamic band and spatializer headroom. Defaults must reproduce the old behaviour
 * exactly; only an explicit pack field may change a number.
 */
public class PackFieldsTest {

    private static AuroraEngine.SessionInfo speaker() {
        return new AuroraEngine.SessionInfo(1, 1000,
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "x");
    }

    @Test
    public void defaultsMatchTheOldCeiling() {
        AuroraEngine.Config config = new AuroraEngine.Config();
        float[] curve = {6f, 6f, 6f, 6f, 6f, 6f};
        config.userCurve = curve;
        float[] out = AuroraEngine.buildGains(config, speaker(), 100);
        for (float value : out) {
            assertTrue("no band may exceed the default +6 dB ceiling", value <= 6.001f);
        }
    }

    @Test
    public void packCeilingShrinksThePreamp() {
        AuroraEngine.Config config = new AuroraEngine.Config();
        config.peakCeilingDb = 4f;
        config.userCurve = new float[]{6f, 6f, 6f, 6f, 6f, 6f};
        float[] out = AuroraEngine.buildGains(config, speaker(), 100);
        for (float value : out) {
            assertTrue("pack ceiling 4 dB must be respected", value <= 4.001f);
        }
    }

    @Test
    public void packLoudnessCapsReplaceTheSpeakerContour() {
        AuroraEngine.Config config = new AuroraEngine.Config();
        config.userCurve = new float[6];
        config.loudnessCapSpeaker = new float[]{6f, 0f, 0f, 0f, 0f, 0f};
        float[] withPack = AuroraEngine.buildGains(config, speaker(), 20);
        AuroraEngine.Config plain = new AuroraEngine.Config();
        plain.userCurve = new float[6];
        float[] reference = AuroraEngine.buildGains(plain, speaker(), 20);
        assertTrue("pack caps may raise the bass beyond the built-in speaker contour",
                withPack[0] > reference[0] + 0.5f);
        assertEquals("a zero pack cap disables the lift on that band", 0f, withPack[1], 0.001f);
        assertTrue("the default contour would have lifted that band", reference[1] > 0.5f);
    }

    @Test
    public void lowMidBandStaysTransparentUnlessAsked() {
        AudioEq.MbcPlan plain = AuroraEngine.buildMbcPlan(new AuroraEngine.Config(), 100);
        assertEquals("default band 1 must stay ratio 1", 1f, plain.ratio[1], 0.001f);

        AuroraEngine.Config config = new AuroraEngine.Config();
        config.mbcLowMidRatio = 1.4f;
        config.mbcLowMidThresholdDb = -12f;
        AudioEq.MbcPlan enabled = AuroraEngine.buildMbcPlan(config, 100);
        assertEquals("pack ratio reaches band 1", 1.4f, enabled.ratio[1], 0.001f);
        assertEquals("pack threshold reaches band 1", -12f, enabled.thresholdDb[1], 0.001f);
        assertEquals("band 0 keeps its own rules", plain.ratio[0], enabled.ratio[0], 0.001f);
    }

    @Test
    public void spatialHeadroomComesFromThePack() {
        AuroraEngine.Config config = new AuroraEngine.Config();
        config.spatialHeadroomDb = 2f;
        assertEquals("pack headroom deepens the spatial ceiling by 2 dB",
                -8f, AuroraEngine.limiterFor(config, true).thresholdDb, 0.001f);
        assertEquals("plain sessions keep the untouched ceiling",
                config.limiter.thresholdDb, AuroraEngine.limiterFor(config, false).thresholdDb, 0.001f);
    }
}