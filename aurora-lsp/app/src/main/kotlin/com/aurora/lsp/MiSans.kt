package com.aurora.lsp

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

internal val MiSans: FontFamily
    @Composable
    @SuppressLint("DiscouragedApi")
    get() {
        val context = LocalContext.current
        return remember(context) {
            // The licensed font is supplied for release builds and absent in a clean checkout.
            val fontId = context.resources.getIdentifier("misans_vf", "font", context.packageName)
            if (fontId == 0) {
                FontFamily.Default
            } else {
                val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
                FontFamily(weights.map { weight ->
                    Font(fontId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
                })
            }
        }
    }
