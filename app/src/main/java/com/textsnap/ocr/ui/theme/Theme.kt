package com.textsnap.ocr.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val TealPrimaryLight = Color(0xFF0F766E)
private val TealOnPrimaryLight = Color(0xFFFFFFFF)
private val TealContainerLight = Color(0xFFCCFBF1)
private val TealOnContainerLight = Color(0xFF042F2E)

private val SlateBackgroundLight = Color(0xFFF8FAFC)
private val SlateSurfaceLight = Color(0xFFFFFFFF)
private val SlateSurfaceVariantLight = Color(0xFFF1F5F9)
private val SlateOnSurfaceLight = Color(0xFF0F172A)
private val SlateOnSurfaceVariantLight = Color(0xFF475569)
private val SlateOutlineLight = Color(0xFFCBD5E1)

private val TealPrimaryDark = Color(0xFF2DD4BF)
private val TealOnPrimaryDark = Color(0xFF042F2E)
private val TealContainerDark = Color(0xFF134E4A)
private val TealOnContainerDark = Color(0xFFCCFBF1)

private val SlateBackgroundDark = Color(0xFF0B1215)
private val SlateSurfaceDark = Color(0xFF131D22)
private val SlateSurfaceVariantDark = Color(0xFF1E293B)
private val SlateOnSurfaceDark = Color(0xFFF1F5F9)
private val SlateOnSurfaceVariantDark = Color(0xFF94A3B8)
private val SlateOutlineDark = Color(0xFF334155)

private val LightColorScheme = lightColorScheme(
    primary = TealPrimaryLight,
    onPrimary = TealOnPrimaryLight,
    primaryContainer = TealContainerLight,
    onPrimaryContainer = TealOnContainerLight,
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF083344),
    background = SlateBackgroundLight,
    onBackground = SlateOnSurfaceLight,
    surface = SlateSurfaceLight,
    onSurface = SlateOnSurfaceLight,
    surfaceVariant = SlateSurfaceVariantLight,
    onSurfaceVariant = SlateOnSurfaceVariantLight,
    outline = SlateOutlineLight,
    outlineVariant = Color(0xFFE2E8F0)
)

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimaryDark,
    onPrimary = TealOnPrimaryDark,
    primaryContainer = TealContainerDark,
    onPrimaryContainer = TealOnContainerDark,
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    background = SlateBackgroundDark,
    onBackground = SlateOnSurfaceDark,
    surface = SlateSurfaceDark,
    onSurface = SlateOnSurfaceDark,
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = SlateOnSurfaceVariantDark,
    outline = SlateOutlineDark,
    outlineVariant = Color(0xFF1E293B)
)

@Composable
fun TextSnapTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
