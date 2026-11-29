package com.aurora.lsp

/**
 * How the two community sections are told apart, and what the service's own answers prove.
 *
 * <p>Deliberately free of Compose and Android: these rules decide whether a shared curve lands in
 * the section its author meant, so they are checked by unit tests instead of by looking at a screen
 * with a live server behind it.
 */
internal object OutputPartition {

    const val SPEAKER = "speaker"
    const val BT = "bt"

    /** Whether the service actually separates the two outputs. */
    enum class Support { Unknown, Supported, Unsupported }

    /**
     * The section a record belongs to.
     *
     * <p>Only an explicit "bt" is Bluetooth. A curve published before outputs existed carries no
     * value, and it was tuned on a speaker when it was published, so it stays a speaker curve.
     */
    fun sectionOf(rawOutput: String?): String = if (rawOutput == BT) BT else SPEAKER

    /** Keeps the records that belong to [output]; the other section's records are dropped. */
    fun <T> attribute(items: List<T>, output: String, sectionOf: (T) -> String): List<T> =
        items.filter { sectionOf(it) == output }

    /**
     * What the two first pages prove about the service.
     *
     * <p>A Bluetooth query answered with a record that is not explicitly Bluetooth, or two answers
     * holding exactly the same records, both mean the filter was ignored. Two empty answers prove
     * nothing unless the service explicitly declares support. Otherwise a different result needs
     * a typed record because the legacy list can change between requests without filtering.
     */
    fun derive(
        speakerIds: Set<Int>,
        bluetoothSections: List<String>,
        bluetoothIds: Set<Int>,
        hasTypedOutput: Boolean,
        partitionConfirmed: Boolean = false
    ): Support = when {
        bluetoothSections.any { it != BT } -> Support.Unsupported
        speakerIds.isNotEmpty() && speakerIds == bluetoothIds -> Support.Unsupported
        !hasTypedOutput && !partitionConfirmed -> Support.Unknown
        else -> Support.Supported
    }

    /**
     * The curve a publish target would send, or null when there is nothing honest to send.
     *
     * <p>The Bluetooth section has no curve of its own while the install follows the speaker curve.
     * Handing back the speaker curve there is the exact mistake this rule exists to prevent.
     */
    fun curveForTarget(
        target: String,
        speakerCurve: FloatArray,
        bluetoothKey: String,
        resolve: (String) -> FloatArray?
    ): FloatArray? = when (target) {
        BT -> if (bluetoothKey.isEmpty()) null else resolve(bluetoothKey)
        SPEAKER -> speakerCurve
        // Neither section: no curve is better than the wrong section's curve.
        else -> null
    }
}
