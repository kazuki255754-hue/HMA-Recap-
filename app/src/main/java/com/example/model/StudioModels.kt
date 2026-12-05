package com.example.model

import android.net.Uri

enum class AppTab {
    STUDIO,
    HISTORY,
    ABOUT
}

enum class AppLanguage {
    EN,
    MY
}

enum class SourceAudioLanguage(
    val code: String,
    val label: String,
    val promptHint: String
) {
    AUTO("auto", "Auto", "auto-detect spoken language"),
    ZH("zh", "Chinese", "Mandarin Chinese"),
    EN("en", "English", "English"),
    JA("ja", "Japanese", "Japanese"),
    KO("ko", "Korean", "Korean"),
    MY("my", "Myanmar", "Burmese / Myanmar"),
    TH("th", "Thai", "Thai")
}

enum class AspectPreset(
    val key: String,
    val label: String,
    val widthRatio: Float,
    val heightRatio: Float,
    val exportWidth: Int,
    val exportHeight: Int
) {
    RATIO_9_16("9:16", "9:16 Portrait", 9f, 16f, 540, 960),
    RATIO_3_4("3:4", "3:4 Vertical", 3f, 4f, 600, 800),
    RATIO_16_9("16:9", "16:9 Landscape", 16f, 9f, 960, 540),
    RATIO_1_1("1:1", "1:1 Square", 1f, 1f, 720, 720),
    RATIO_4_5("4:5", "4:5 Feed", 4f, 5f, 640, 800),
    ORIGINAL("Original", "Original", 16f, 10f, 720, 720)
}

enum class ScreenFitMode(val label: String) {
    FIT("Fit"),
    FILL("Fill")
}

enum class BlurMaskStyle {
    BOX,
    FILM_STRIP
}

data class BlurMaskConfig(
    val enabled: Boolean = true,
    val yPercent: Int = 0,
    val heightPercent: Int = 0,
    val widthPercent: Int = 0,
    val strengthPercent: Int = 0,
    val style: BlurMaskStyle = BlurMaskStyle.BOX
) {
    fun formatValue(value: Int): String = if (value > 0) "+$value%" else "$value%"

    fun summaryText(): String = if (!enabled) {
        "Disabled (Off)"
    } else {
        "Y:${formatValue(yPercent)} H:${formatValue(heightPercent)} W:${formatValue(widthPercent)} B:${formatValue(strengthPercent)}"
    }

    fun normalizedCenterY(): Float = ((82f + yPercent * 0.7f) / 100f).coerceIn(0.06f, 0.94f)
    fun normalizedHeight(): Float = ((22f + heightPercent * 0.3f) / 100f).coerceIn(0.08f, 0.80f)
    fun normalizedWidth(): Float = if (style == BlurMaskStyle.FILM_STRIP) {
        1f
    } else {
        ((86f + widthPercent * 0.3f) / 100f).coerceIn(0.30f, 1.0f)
    }
}

data class AudioMixSettings(
    val narrationGainPercent: Int = 115,
    val originalBgmPercent: Int = 22,
    val autoDuckingEnabled: Boolean = true
) {
    fun summaryText(): String = if (originalBgmPercent <= 0) {
        "Voice ${narrationGainPercent}% • Original Mute"
    } else if (autoDuckingEnabled) {
        "Voice ${narrationGainPercent}% • BGM ${originalBgmPercent}% (Auto-Duck)"
    } else {
        "Voice ${narrationGainPercent}% • BGM ${originalBgmPercent}%"
    }
}

enum class VoiceGender {
    MALE,
    FEMALE
}

data class VoicePersona(
    val id: String,
    val label: String,
    val shortBadge: String,
    val burmeseTagline: String,
    val gender: VoiceGender,
    val pitch: Float,
    val voiceStyleHint: String = "clear, engaging movie recap storytelling tone",
    val fallbackPitch: Float = pitch
)

val StudioVoiceCatalog = listOf(
    VoicePersona("Charon", "Charon (ယောက်ျားလေး ၁ • Default)", "M1", "အသံဩဇာရှိ (Deep Recap)", VoiceGender.MALE, 0.84f, "deep, authoritative, resonant adult male movie narrator", fallbackPitch = 0.75f),
    VoicePersona("Orus", "Orus (ယောက်ျားလေး ၂)", "M2", "တည်ငြိမ်လေးနက် (Firm Baritone)", VoiceGender.MALE, 0.86f, "firm, warm, grounded adult male baritone storyteller", fallbackPitch = 0.76f),
    VoicePersona("Alnilam", "Alnilam (ယောက်ျားလေး ၃)", "M3", "အသံခိုင်မာ (Cinema Bass)", VoiceGender.MALE, 0.82f, "rich, low-pitched cinematic adult male bass narrator", fallbackPitch = 0.74f),
    VoicePersona("Fenrir", "Fenrir (ယောက်ျားလေး ၄)", "M4", "စိတ်လှုပ်ရှားဖွယ် (Dramatic)", VoiceGender.MALE, 0.89f, "dramatic, intense, expressive adult male film narrator", fallbackPitch = 0.76f),
    VoicePersona("Iapetus", "Iapetus (ယောက်ျားလေး ၅)", "M5", "ကြည်လင်တည်ငြိမ် (Clear Male)", VoiceGender.MALE, 0.92f, "clear, articulate adult male documentary narrator", fallbackPitch = 0.77f),
    VoicePersona("Puck", "Puck (ယောက်ျားလေး ၆)", "M6", "သွက်လက်ကြည်လင် (Upbeat)", VoiceGender.MALE, 0.95f, "energetic, crisp, upbeat male movie narrator", fallbackPitch = 0.78f),
    VoicePersona("Kore", "Kore (မိန်းကလေး ၁)", "F1", "ပြတ်သားတည်ငြိမ် (Firm)", VoiceGender.FEMALE, 1.06f, "clear, confident, steady female movie narrator", fallbackPitch = 1.06f),
    VoicePersona("Aoede", "Aoede (မိန်းကလေး ၂)", "F2", "နူးညံ့သာယာ (Breezy)", VoiceGender.FEMALE, 1.14f, "warm, gentle, melodious female storyteller", fallbackPitch = 1.14f),
    VoicePersona("Leda", "Leda (မိန်းကလေး ၃)", "F3", "နုပျိုသွက်လက် (Youthful)", VoiceGender.FEMALE, 1.22f, "youthful, lively, expressive female film recap narrator", fallbackPitch = 1.22f)
)

data class TimeRangeMs(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

const val MIN_VIDEO_SPEED = 0.65f
const val MAX_VIDEO_SPEED = 1.60f

data class ScenePart(
    val id: Int,
    val startSec: Long,
    val endSec: Long,
    val originalText: String = "",
    val burmeseText: String = "",
    val sourceSegments: List<TimeRangeMs> = emptyList(),
    val splitVideoPath: String? = null,
    val extractedAudioPath: String? = null,
    val manualVideoSpeed: Float? = null,
    val appliedVideoSpeed: Float = 1.0f,
    val narrationDurationMs: Long = 0L
) {
    val durationSec: Long get() = (endSec - startSec).coerceAtLeast(1L)
    val startFormatted: String get() = formatDurationMmSs(startSec)
    val endFormatted: String get() = formatDurationMmSs(endSec)
}

sealed interface AiUiState {
    data object Idle : AiUiState
    data class Loading(val statusText: String) : AiUiState
    data class Success(val badgeText: String, val metaText: String, val outputText: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

sealed interface AudioTranslateUiState {
    data object Idle : AudioTranslateUiState
    data class Processing(val progressPercent: Int, val statusText: String) : AudioTranslateUiState
    data class Completed(val partsCount: Int, val extractedCount: Int) : AudioTranslateUiState
    data class Error(val message: String) : AudioTranslateUiState
}

sealed interface DubbingUiState {
    data object Idle : DubbingUiState
    data class Dubbing(val progressPercent: Int, val statusText: String) : DubbingUiState
    data class Completed(val partsCount: Int) : DubbingUiState
    data class Error(val message: String) : DubbingUiState
}

data class RenderedMp4Part(
    val partNumber: Int,
    val durationSec: Long,
    val timeRangeLabel: String,
    val narrationText: String,
    val outputUri: Uri,
    val filePath: String,
    val fileName: String,
    val fileSizeMb: String,
    val videoSpeed: Float = 1.0f,
    val isAutoSpeedSynced: Boolean = false,
    val usedGeminiTts: Boolean = true
)

sealed interface RenderUiState {
    data object Idle : RenderUiState
    data class Rendering(val progressPercent: Int, val statusText: String) : RenderUiState
    data class Completed(
        val outputUri: Uri,
        val filePath: String,
        val fileName: String,
        val fileSizeMb: String,
        val partsCount: Int,
        val totalDurationSec: Long
    ) : RenderUiState
    data class Error(val message: String) : RenderUiState
}

fun formatDurationMmSs(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
