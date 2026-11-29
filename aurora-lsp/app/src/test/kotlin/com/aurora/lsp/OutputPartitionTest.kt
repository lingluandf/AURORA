package com.aurora.lsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the rules that keep the two community sections apart.
 *
 * <p>The service the app talks to today ignores the `output` query: both sections are answered with
 * the same records, none carrying an output. So these rules are the only thing standing between a
 * speaker curve and the Bluetooth section, and they are asserted here rather than by watching a
 * screen against a live server.
 */
class OutputPartitionTest {

    private data class Row(val id: Int, val output: String)

    private fun row(id: Int, output: String) = Row(id, output)

    // ---- 归区 ----

    @Test
    fun aRecordWithoutAnOutputBelongsToTheSpeakerSection() {
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf(null))
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf(""))
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf("speaker"))
    }

    @Test
    fun onlyAnExplicitBtIsBluetooth() {
        assertEquals(OutputPartition.BT, OutputPartition.sectionOf("bt"))
        // Values the service never defined must not lift a record into the Bluetooth section.
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf("BT"))
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf("bluetooth"))
        assertEquals(OutputPartition.SPEAKER, OutputPartition.sectionOf("xyz"))
    }

    @Test
    fun oneMixedResponseNeverCrossesSections() {
        val batch = listOf(row(1, "speaker"), row(2, "bt"), row(3, "speaker"))
        val speaker = OutputPartition.attribute(batch, OutputPartition.SPEAKER) { it.output }
        val bluetooth = OutputPartition.attribute(batch, OutputPartition.BT) { it.output }
        assertEquals(listOf(1, 3), speaker.map { it.id })
        assertEquals(listOf(2), bluetooth.map { it.id })
    }

    @Test
    fun aPageCannotLeakIntoTheOtherSection() {
        // A speaker page answered with a Bluetooth record: dropped, not appended.
        val page = listOf(row(9, "bt"))
        assertTrue(OutputPartition.attribute(page, OutputPartition.SPEAKER) { it.output }.isEmpty())
        // And the reverse: a Bluetooth page holding a speaker record keeps nothing.
        val other = listOf(row(9, "speaker"))
        assertTrue(OutputPartition.attribute(other, OutputPartition.BT) { it.output }.isEmpty())
    }

    // ---- 能力判定 ----

    @Test
    fun anAnswerThatIgnoresTheQueryIsNotSupport() {
        // The live shape: both queries answered with the same two speaker records.
        val same = setOf(1, 2)
        assertEquals(
            OutputPartition.Support.Unsupported,
            OutputPartition.derive(same, listOf("speaker", "speaker"), same, hasTypedOutput = false)
        )
    }

    @Test
    fun aBtQueryAnsweredWithSpeakerRecordsIsNotSupport() {
        assertEquals(
            OutputPartition.Support.Unsupported,
            OutputPartition.derive(setOf(1, 2), listOf("speaker"), setOf(1), hasTypedOutput = true)
        )
    }

    @Test
    fun anEmptyBtSectionOnAWorkingServiceIsSupport() {
        // The speaker records report their output explicitly; the Bluetooth section is empty.
        assertEquals(
            OutputPartition.Support.Supported,
            OutputPartition.derive(setOf(1, 2), emptyList(), emptySet(), hasTypedOutput = true)
        )
    }

    @Test
    fun aLegacyFeedCanChangeBetweenRequestsWithoutGainingOutputSupport() {
        assertEquals(
            OutputPartition.Support.Unknown,
            OutputPartition.derive(setOf(1), emptyList(), emptySet(), hasTypedOutput = false)
        )
    }

    @Test
    fun aCommunityHoldingOnlyBtCurvesIsStillSupport() {
        // Poster only ever publishes Bluetooth: the speaker side is empty, yet the answers differ,
        // which is what proves the filter ran.
        assertEquals(
            OutputPartition.Support.Supported,
            OutputPartition.derive(emptySet(), listOf("bt"), setOf(7), hasTypedOutput = true)
        )
    }

    @Test
    fun twoEmptyAnswersProveNothingAndFailClosed() {
        assertEquals(
            OutputPartition.Support.Unknown,
            OutputPartition.derive(emptySet(), emptyList(), emptySet(), hasTypedOutput = false)
        )
    }

    @Test
    fun anEmptyCommunityCanPublishWhenTheServiceConfirmsPartitions() {
        assertEquals(
            OutputPartition.Support.Supported,
            OutputPartition.derive(emptySet(), emptyList(), emptySet(), hasTypedOutput = false, partitionConfirmed = true)
        )
    }

    // ---- 发布曲线来源 ----

    @Test
    fun theSpeakerTargetPublishesTheSpeakerCurve() {
        val speaker = floatArrayOf(1f, 2f)
        val chosen = OutputPartition.curveForTarget(
            OutputPartition.SPEAKER, speaker, "punch"
        ) { floatArrayOf(9f) }
        assertSame(speaker, chosen)
    }

    @Test
    fun theBluetoothTargetPublishesTheBluetoothCurve() {
        val bluetooth = floatArrayOf(9f, 9f)
        val chosen = OutputPartition.curveForTarget(
            OutputPartition.BT, floatArrayOf(1f, 2f), "punch"
        ) { bluetooth }
        assertSame(bluetooth, chosen)
    }

    @Test
    fun theBluetoothTargetWithoutItsOwnConfigHasNoCurve() {
        // Following the speaker curve is not a Bluetooth tuning: nothing may be published.
        assertNull(
            OutputPartition.curveForTarget(
                OutputPartition.BT, floatArrayOf(1f, 2f), ""
            ) { floatArrayOf(9f) }
        )
    }

    @Test
    fun anUnknownTargetNeverFallsBackToTheSpeakerCurve() {
        assertNull(
            OutputPartition.curveForTarget("", floatArrayOf(1f, 2f), "punch") { null }
        )
    }

    // ---- 保存蓝牙不动扬声器 ----

    @Test
    fun savingABluetoothCurveWritesOnlyTheBluetoothKey() {
        val command = bluetoothPresetCommand("u123")
        assertTrue(command.contains(AuroraEngine.K_BT_PRESET))
        // Every key that shapes the speaker sound has to keep its value.
        val speakerKeys = listOf(
            AuroraEngine.K_PRESET,
            AuroraEngine.K_STRENGTH,
            AuroraEngine.K_GEQ,
            AuroraEngine.K_GEQ_SAVED
        )
        for (key in speakerKeys) {
            assertFalse("saving a Bluetooth curve must not write $key", command.contains(key))
        }
    }

    @Test
    fun clearingTheBluetoothChoiceWritesOnlyTheBluetoothKey() {
        val command = bluetoothPresetCommand("")
        assertTrue(command.startsWith("settings delete global " + AuroraEngine.K_BT_PRESET))
        assertFalse(command.contains(AuroraEngine.K_PRESET + " "))
    }
}
