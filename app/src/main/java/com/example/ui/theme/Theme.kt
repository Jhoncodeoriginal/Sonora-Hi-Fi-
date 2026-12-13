package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import coil.compose.rememberAsyncImagePainter
import com.example.R
import com.example.model.AppThemeMode
import com.example.model.AppearanceSettings
import com.example.viewmodel.DynamicPaletteColors
import java.io.File

private val SonoraLightColors = lightColorScheme(
    primary = DeepAmberLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF451A03),
    secondary = CopperAccent,
    onSecondary = Color.White,
    background = AlabasterBg,
    onBackground = OnLightPrimary,
    surface = AlabasterSurface,
    onSurface = OnLightPrimary,
    surfaceVariant = AlabasterSurfaceHigh,
    onSurfaceVariant = OnLightSecondary,
    outline = AlabasterBorder
)

private val SonoraDarkColors = darkColorScheme(
    primary = AmberGold,
    onPrimary = Color(0xFF1B1200),
    primaryContainer = Color(0xFF3E2904),
    onPrimaryContainer = AmberGlow,
    secondary = CopperAccent,
    onSecondary = Color.White,
    background = ObsidianBg,
    onBackground = OnDarkPrimary,
    surface = ObsidianSurface,
    onSurface = OnDarkPrimary,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = OnDarkSecondary,
    outline = ObsidianBorder
)

private val SonoraAmoledColors = darkColorScheme(
    primary = AmberGlow,
    onPrimary = Color(0xFF140D00),
    primaryContainer = Color(0xFF2B1C03),
    onPrimaryContainer = AmberGlow,
    secondary = CopperAccent,
    onSecondary = Color.White,
    background = AmoledBlack,
    onBackground = OnDarkPrimary,
    surface = AmoledSurface,
    onSurface = OnDarkPrimary,
    surfaceVariant = AmoledSurfaceHigh,
    onSurfaceVariant = OnDarkSecondary,
    outline = Color(0xFF23232A)
)

@Composable
fun SonoraTheme(
    appearance: AppearanceSettings,
    dynamicColors: DynamicPaletteColors,
    currentArtworkModel: Any?,
    content: @Composable () -> Unit
) {
    val animPrimary by animateColorAsState(
        targetValue = if (appearance.themeMode == AppThemeMode.DYNAMIC) {
            if (dynamicColors.dominant.luminance() < 0.2f) AmberGold else dynamicColors.dominant
        } else AmberGold,
        animationSpec = tween(500),
        label = "dynamicPrimary"
    )
    val animBg by animateColorAsState(
        targetValue = if (appearance.themeMode == AppThemeMode.DYNAMIC) {
            dynamicColors.darkMuted
        } else ObsidianBg,
        animationSpec = tween(500),
        label = "dynamicBg"
    )
    val animSurface by animateColorAsState(
        targetValue = if (appearance.themeMode == AppThemeMode.DYNAMIC) {
            dynamicColors.surfaceTint.copy(alpha = 0.72f)
        } else ObsidianSurface,
        animationSpec = tween(500),
        label = "dynamicSurface"
    )

    val colorScheme = when (appearance.themeMode) {
        AppThemeMode.LIGHT -> SonoraLightColors
        AppThemeMode.DARK -> SonoraDarkColors
        AppThemeMode.AMOLED -> SonoraAmoledColors
        AppThemeMode.DYNAMIC -> darkColorScheme(
            primary = animPrimary,
            onPrimary = if (animPrimary.luminance() > 0.5f) Color(0xFF120C00) else Color.White,
            primaryContainer = animPrimary.copy(alpha = 0.24f),
            onPrimaryContainer = Color.White,
            secondary = AmberGlow,
            onSecondary = Color(0xFF120C00),
            background = animBg,
            onBackground = Color(0xFFF8FAFC),
            surface = animSurface,
            onSurface = Color(0xFFF8FAFC),
            surfaceVariant = animSurface.copy(alpha = 0.88f),
            onSurfaceVariant = Color(0xFFCBD5E1),
            outline = Color.White.copy(alpha = 0.16f)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val isLightIcons = appearance.themeMode == AppThemeMode.LIGHT &&
                    appearance.customBackgroundPath == null
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = isLightIcons
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = isLightIcons
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SonoraTypography
    ) {
        SonoraBackgroundSurface(
            appearance = appearance,
            dynamicColors = dynamicColors,
            currentArtworkModel = currentArtworkModel,
            content = content
        )
    }
}

@Composable
private fun SonoraBackgroundSurface(
    appearance: AppearanceSettings,
    dynamicColors: DynamicPaletteColors,
    currentArtworkModel: Any?,
    content: @Composable () -> Unit
) {
    val customBgFile = appearance.customBackgroundPath?.let { File(it) }?.takeIf { it.exists() }
    val backdropModel: Any? = when {
        customBgFile != null -> customBgFile
        appearance.themeMode == AppThemeMode.DYNAMIC -> currentArtworkModel ?: R.drawable.img_default_album_art_1797136061160
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (backdropModel != null) {
            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.backgroundBlurDp > 0.5f) {
                Modifier.blur(
                    radius = appearance.backgroundBlurDp.dp,
                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                )
            } else {
                Modifier
            }

            Image(
                painter = rememberAsyncImagePainter(model = backdropModel),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
            )

            // Adaptive readability scrim driven by user's Opacity slider (and softened blur fallback on API < 31)
            val isLight = appearance.themeMode == AppThemeMode.LIGHT
            val scrimBase = if (isLight) Color(0xFFF7F5F0) else Color(0xFF08090D)
            val preApi31BlurBoost = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                (appearance.backgroundBlurDp / 40f) * 0.25f
            } else 0f
            val scrimAlpha = (1f - appearance.backgroundOpacity + preApi31BlurBoost).coerceIn(0.18f, 0.94f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                scrimBase.copy(alpha = (scrimAlpha * 0.88f).coerceIn(0.15f, 0.95f)),
                                scrimBase.copy(alpha = scrimAlpha),
                                scrimBase.copy(alpha = (scrimAlpha + 0.12f).coerceIn(0.25f, 0.97f))
                            )
                        )
                    )
            )
        } else if (appearance.themeMode == AppThemeMode.DARK) {
            // Subtle luxury acoustic radial glow in default Dark Studio mode
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF1A1612).copy(alpha = 0.55f),
                                ObsidianBg,
                                Color(0xFF0A0B10)
                            )
                        )
                    )
            )
        } else if (appearance.themeMode == AppThemeMode.DYNAMIC) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                dynamicColors.dominant.copy(alpha = 0.45f),
                                dynamicColors.darkMuted
                            )
                        )
                    )
            )
        }

        content()
    }
}
