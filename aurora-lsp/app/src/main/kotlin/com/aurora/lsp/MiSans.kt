package com.aurora.lsp

import com.aurora.audio.lsp.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * MiSans, bundled rather than borrowed from the system.
 *
 * <p>The ROM ships MiSans, so on a Xiaomi phone the system default already looks like this. It is
 * bundled anyway: a family resolved by the platform is not guaranteed across ROM versions or
 * devices, and every string in this app is part of the instrument character. One variable file
 * covers the whole weight ladder, so the APK carries it once instead of four times.
 *
 * <p>Used under the MiSans licence, which requires the app to say so - see the About screen.
 */
internal val MiSans = FontFamily(
    Font(
        R.font.misans_vf,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        R.font.misans_vf,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        R.font.misans_vf,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        R.font.misans_vf,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    )
)