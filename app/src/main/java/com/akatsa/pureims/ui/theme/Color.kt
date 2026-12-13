package com.akatsa.pureims.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * PureIMS static palette (used when dynamic color is off / pre-Android 12).
 *
 * Signal-teal accent on slate neutrals — chosen for radio/telecom, not decoration:
 * teal carries "signal / connection" meaning and stays distinct from stock purple.
 * On Android 12+ dynamic color still wins by default (native fit); these roles are
 * the brand fallback and the dark palette is designed, not inverted.
 */
val SignalTealLight = Color(0xFF00696D)
val SignalTealLightContainer = Color(0xFF6FF6F9)
val SlateLightBackground = Color(0xFFF7FAFA)
val SlateLightSurface = Color(0xFFF7FAFA)

val SignalTealDark = Color(0xFF4CDADA)
val SignalTealDarkContainer = Color(0xFF004F52)
val SlateDarkBackground = Color(0xFF0E1516)
val SlateDarkSurface = Color(0xFF0E1516)
