package com.example.model

enum class AppThemeMode(val key: String) {
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled"),
    DYNAMIC("dynamic");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

data class AppearanceSettings(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val customBackgroundPath: String? = null,
    val backgroundOpacity: Float = 0.55f, // 0.05f..0.95f
    val backgroundBlurDp: Float = 18f     // 0f..40f
)

data class EqPreset(
    val id: String,
    val name: String,
    val bandsDb: List<Float>, // 10 bands, -12f..+12f dB
    val isCustom: Boolean = false
)

object EqConstants {
    val BAND_FREQUENCIES_HZ = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val BAND_LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val BUILT_IN_PRESETS = listOf(
        EqPreset(
            id = "flat",
            name = "Plano",
            bandsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        ),
        EqPreset(
            id = "rock",
            name = "Rock",
            bandsDb = listOf(4.5f, 3.5f, 2.0f, -0.5f, -1.5f, 0.5f, 2.5f, 4.0f, 4.5f, 3.5f)
        ),
        EqPreset(
            id = "pop",
            name = "Pop",
            bandsDb = listOf(-1.0f, 1.5f, 3.5f, 4.0f, 2.5f, 0f, -1.0f, -0.5f, 1.5f, 2.5f)
        ),
        EqPreset(
            id = "jazz",
            name = "Jazz",
            bandsDb = listOf(3.0f, 2.5f, 1.0f, 2.0f, -1.5f, -1.5f, 0f, 1.5f, 3.0f, 3.5f)
        ),
        EqPreset(
            id = "classical",
            name = "Clásica",
            bandsDb = listOf(4.0f, 3.0f, 2.0f, 1.0f, -1.0f, -1.0f, 0f, 2.0f, 3.5f, 4.5f)
        ),
        EqPreset(
            id = "deep_bass",
            name = "Bajos profundos",
            bandsDb = listOf(7.5f, 6.5f, 4.5f, 2.0f, 0f, -0.5f, 0.5f, 1.5f, 2.0f, 1.5f)
        )
    )
}

data class AudioDspSettings(
    val equalizerEnabled: Boolean = true,
    val selectedPresetId: String = "flat",
    val bandLevelsDb: List<Float> = List(10) { 0f },
    val bassBoostStrength: Int = 0,     // 0..1000
    val virtualizerStrength: Int = 0,   // 0..1000
    val channelBalance: Float = 0f,     // -1f (Left) .. 0f (Center) .. +1f (Right)
    val crossfadeSeconds: Int = 0       // 0 (Gapless) .. 12 seconds
)
