package com.aurora.lsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The scroll hand-off on a page with a large mark.
 *
 * <p>Two states look alike from the outside and must not: a page that has no large mark, and a page
 * that has one that has not been measured yet. Treating them the same put the compact label on
 * screen on the very first frame, on top of the large mark still showing the same word.
 */
class LabelFadeTest {

    @Test
    fun plainPageAlwaysShowsItsLabel() {
        assertEquals(1f, labelFade(scroll = 0, heroPx = 0, hasHero = false), 0f)
        assertEquals(1f, labelFade(scroll = 900, heroPx = 0, hasHero = false), 0f)
    }

    @Test
    fun unmeasuredHeroKeepsTheLabelHidden() {
        assertEquals(0f, labelFade(scroll = 0, heroPx = 0, hasHero = true), 0f)
        assertEquals(0f, labelFade(scroll = 400, heroPx = 0, hasHero = true), 0f)
    }

    @Test
    fun labelStaysHiddenWhileTheHeroIsOnScreen() {
        assertEquals(0f, labelFade(scroll = 0, heroPx = 1000, hasHero = true), 0f)
        assertTrue(labelFade(scroll = 400, heroPx = 1000, hasHero = true) < 0.01f)
    }

    @Test
    fun labelIsFullyInOnceTheHeroHasGone() {
        assertEquals(1f, labelFade(scroll = 1000, heroPx = 1000, hasHero = true), 0f)
        assertEquals(1f, labelFade(scroll = 4000, heroPx = 1000, hasHero = true), 0f)
    }

    @Test
    fun handOffRisesMonotonically() {
        val samples = (0..1000 step 50).map { labelFade(it, 1000, true) }
        assertEquals(samples.sorted(), samples)
        assertTrue(samples.last() > samples.first())
    }
}