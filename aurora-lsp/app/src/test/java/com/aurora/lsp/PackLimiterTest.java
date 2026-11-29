package com.aurora.lsp;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Regression cover for device-pack limiter fields.
 *
 * <p>The parser used to require all four limiter fields before it would build a config. The first
 * two packs that shipped with only {@code releaseMs} were therefore accepted, written to Settings
 * and then ignored: the limiter fell back to the default release and the change the pack described
 * never reached the DSP. Nothing failed, so no test failed either.
 */
public class PackLimiterTest {

    private static final float TOLERANCE = 0.001f;

    @Test
    public void releaseOnlyKeepsItsReleaseAndInheritsTheRest() {
        AudioEq.LimiterConfig cfg = AuroraEngine.limiterFrom(
                Double.NaN, Double.NaN, Double.NaN, 200d, AuroraEngine.DEFAULT_LIMITER);

        assertEquals(200f, cfg.releaseMs, TOLERANCE);
        assertEquals(AuroraEngine.DEFAULT_LIMITER.thresholdDb, cfg.thresholdDb, TOLERANCE);
        assertEquals(AuroraEngine.DEFAULT_LIMITER.ratio, cfg.ratio, TOLERANCE);
        assertEquals(AuroraEngine.DEFAULT_LIMITER.attackMs, cfg.attackMs, TOLERANCE);
    }

    @Test
    public void outOfRangeFieldFallsBackOnItsOwn() {
        // A release of 5 s is not a limiter, but it must not cost the pack its other three fields.
        AudioEq.LimiterConfig cfg = AuroraEngine.limiterFrom(
                -3d, 4d, 10d, 5000d, AuroraEngine.DEFAULT_LIMITER);

        assertEquals(-3f, cfg.thresholdDb, TOLERANCE);
        assertEquals(4f, cfg.ratio, TOLERANCE);
        assertEquals(10f, cfg.attackMs, TOLERANCE);
        assertEquals(AuroraEngine.DEFAULT_LIMITER.releaseMs, cfg.releaseMs, TOLERANCE);
    }

    @Test
    public void nothingGivenMeansTheDefaultShape() {
        AudioEq.LimiterConfig cfg = AuroraEngine.limiterFrom(
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, AuroraEngine.DEFAULT_LIMITER);

        assertEquals(AuroraEngine.DEFAULT_LIMITER.thresholdDb, cfg.thresholdDb, TOLERANCE);
        assertEquals(AuroraEngine.DEFAULT_LIMITER.releaseMs, cfg.releaseMs, TOLERANCE);
    }

    @Test
    public void infiniteValueIsTreatedAsMissing() {
        AudioEq.LimiterConfig cfg = AuroraEngine.limiterFrom(
                Double.POSITIVE_INFINITY, Double.NaN, Double.NaN, Double.NaN,
                AuroraEngine.DEFAULT_LIMITER);

        assertEquals(AuroraEngine.DEFAULT_LIMITER.thresholdDb, cfg.thresholdDb, TOLERANCE);
    }
}