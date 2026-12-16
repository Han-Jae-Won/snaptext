package com.snaptext

import android.content.Context
import com.snaptext.ocr.OcrLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class OutputMode(val label: String) {
    RESULT("결과 보고 고르기"),
    AUTO_COPY("바로 복사"),
    APP("지정한 앱으로 바로 보내기"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("휴대폰 설정 따르기"),
    LIGHT("밝게"),
    DARK("어둡게"),
}

enum class OcrEngineType(val label: String, val desc: String) {
    MLKIT("구글 ML Kit", "한글 인식이 더 정확한 편이에요 (기본)"),
    RAPID("RapidOCR", "기존 엔진"),
}

data class Settings(
    val engine: OcrEngineType = OcrEngineType.MLKIT,
    val output: OutputMode = OutputMode.RESULT,
    val targetPackage: String? = null,
    val targetLabel: String? = null,
    val language: OcrLanguage = OcrLanguage.KOREAN,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val onboarded: Boolean = false,
)

val OcrLanguage.label: String
    get() = when (this) {
        OcrLanguage.KOREAN -> "한글 + 영문"
        OcrLanguage.ENGLISH -> "영문 + 숫자 전용"
    }

/** Small SharedPreferences-backed settings store shared across the app. */
class SettingsRepository private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings

    private fun read() = Settings(
        engine = enumOr(prefs.getString("engine", null), OcrEngineType.MLKIT),
        output = enumOr(prefs.getString("output", null), OutputMode.RESULT),
        targetPackage = prefs.getString("targetPackage", null),
        targetLabel = prefs.getString("targetLabel", null),
        language = enumOr(prefs.getString("language", null), OcrLanguage.KOREAN),
        theme = enumOr(prefs.getString("theme", null), ThemeMode.SYSTEM),
        onboarded = prefs.getBoolean("onboarded", false),
    )

    fun update(change: (Settings) -> Settings) {
        val s = change(_settings.value)
        prefs.edit()
            .putString("engine", s.engine.name)
            .putString("output", s.output.name)
            .putString("targetPackage", s.targetPackage)
            .putString("targetLabel", s.targetLabel)
            .putString("language", s.language.name)
            .putString("theme", s.theme.name)
            .putBoolean("onboarded", s.onboarded)
            .apply()
        _settings.value = s
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    companion object {
        @Volatile private var instance: SettingsRepository? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: SettingsRepository(context.applicationContext).also { instance = it }
        }
    }
}
