package com.snaptext

import android.content.Context
import com.snaptext.ocr.OcrLanguage
import com.snaptext.ocr.ReadMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore

enum class OutputMode(val label: String) {
    RESULT("글자 보여 주기"),
    AUTO_COPY("바로 복사"),
    APP("고른 앱으로 바로 보내기"),
    PHOTO_SHARE("글자 없이 사진만 공유"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("휴대폰 설정 따르기"),
    LIGHT("밝게"),
    DARK("어둡게"),
}

data class Settings(
    val output: OutputMode = OutputMode.RESULT,
    val targetPackage: String? = null,
    val targetLabel: String? = null,
    val language: OcrLanguage = OcrLanguage.KOREAN,
    /** Read as print, as handwriting, or try both when the print reading is poor. */
    val readMode: ReadMode = ReadMode.AUTO,
    /** Closed the "download the handwriting model" card; only an explicit 손글씨 choice shows it again. */
    val handwritingOfferClosed: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val livePreview: Boolean = true,
    val autoCapture: Boolean = false,
    /** Cut out and flatten the page in a photo before reading it. */
    val straightenPage: Boolean = true,
    val pcServer: Boolean = false,
    val pcMethod: PcMethod = PcMethod.BROWSER,
    val myEmail: String = "",
    val returnAfterSend: Boolean = false,
    val mergeParagraphs: Boolean = true,
    /** "# 태그만": results hold only the hashtags in the photo. */
    val tagsOnly: Boolean = false,
    /** A first photo was taken, so the hint on the camera is not needed any more. */
    val onboarded: Boolean = false,
    /** How many records to keep besides the pinned ones; 0 keeps them all. Nothing is deleted before the user chose. */
    val historyLimit: Int = 0,
    val historyLimitChosen: Boolean = false,
    /** Saved words of "글자 찾기". */
    val findWords: List<String> = emptyList(),
    val quizReminder: Boolean = false,
    val couponReminder: Boolean = true,
    /** The hour of the day for both reminders. */
    val reminderHour: Int = 9,
    /** "기록 안 남기기": photos and texts are not kept, and sharing goes through 개인정보 가리기. Stays on until switched off. */
    val privateMode: Boolean = false,
    /** 또박이 tells about one feature a day. */
    val dailyTip: Boolean = true,
    /** The day (yyyy-mm-dd) of the last tip, and the name of its [DailyTip]. */
    val tipDay: String? = null,
    val lastTip: String? = null,
) {
    /** What happens after a photo. A private one is always shown first: nothing is copied or sent on its own. */
    val outputNow: OutputMode get() = if (privateMode) OutputMode.RESULT else output
}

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

    init {
        forgetGeminiKey()
    }

    /** The AI summary is gone: earlier versions may have left its API key (and the key it was encrypted with) here. */
    private fun forgetGeminiKey() {
        if (!prefs.contains("geminiApiKey")) return
        prefs.edit().remove("geminiApiKey").apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("snaptext_secret_v1") }
    }

    private fun read() = Settings(
        output = enumOr(prefs.getString("output", null), OutputMode.RESULT),
        targetPackage = prefs.getString("targetPackage", null),
        targetLabel = prefs.getString("targetLabel", null),
        language = enumOr(prefs.getString("language", null), OcrLanguage.KOREAN),
        readMode = enumOr(prefs.getString("readMode", null), ReadMode.AUTO),
        handwritingOfferClosed = prefs.getBoolean("handwritingOfferClosed", false),
        theme = enumOr(prefs.getString("theme", null), ThemeMode.SYSTEM),
        livePreview = prefs.getBoolean("livePreview", true),
        autoCapture = prefs.getBoolean("autoCapture", false),
        straightenPage = prefs.getBoolean("straightenPage", true),
        pcServer = prefs.getBoolean("pcServer", false),
        pcMethod = enumOr(prefs.getString("pcMethod", null), PcMethod.BROWSER),
        myEmail = prefs.getString("myEmail", null).orEmpty(),
        returnAfterSend = prefs.getBoolean("returnAfterSend", false),
        mergeParagraphs = prefs.getBoolean("mergeParagraphs", true),
        tagsOnly = prefs.getBoolean("tagsOnly", false),
        onboarded = prefs.getBoolean("onboarded", false),
        historyLimit = prefs.getInt("historyLimit", 0),
        historyLimitChosen = prefs.getBoolean("historyLimitChosen", false),
        findWords = prefs.getString("findWords", null).orEmpty().lines().filter(String::isNotBlank),
        quizReminder = prefs.getBoolean("quizReminder", false),
        couponReminder = prefs.getBoolean("couponReminder", true),
        reminderHour = prefs.getInt("reminderHour", 9),
        privateMode = prefs.getBoolean("privateMode", false),
        dailyTip = prefs.getBoolean("dailyTip", true),
        tipDay = prefs.getString("tipDate", null),
        lastTip = prefs.getString("lastTip", null),
    )

    fun update(change: (Settings) -> Settings) {
        val s = change(_settings.value)
        prefs.edit()
            .putString("output", s.output.name)
            .putString("targetPackage", s.targetPackage)
            .putString("targetLabel", s.targetLabel)
            .putString("language", s.language.name)
            .putString("readMode", s.readMode.name)
            .putBoolean("handwritingOfferClosed", s.handwritingOfferClosed)
            .putString("theme", s.theme.name)
            .putBoolean("livePreview", s.livePreview)
            .putBoolean("autoCapture", s.autoCapture)
            .putBoolean("straightenPage", s.straightenPage)
            .putBoolean("pcServer", s.pcServer)
            .putString("pcMethod", s.pcMethod.name)
            .putString("myEmail", s.myEmail.trim())
            .putBoolean("returnAfterSend", s.returnAfterSend)
            .putBoolean("mergeParagraphs", s.mergeParagraphs)
            .putBoolean("tagsOnly", s.tagsOnly)
            .putBoolean("onboarded", s.onboarded)
            .putInt("historyLimit", s.historyLimit)
            .putBoolean("historyLimitChosen", s.historyLimitChosen)
            .putString("findWords", s.findWords.joinToString("\n"))
            .putBoolean("quizReminder", s.quizReminder)
            .putBoolean("couponReminder", s.couponReminder)
            .putInt("reminderHour", s.reminderHour)
            .putBoolean("privateMode", s.privateMode)
            .putBoolean("dailyTip", s.dailyTip)
            // Not "tipDay": the first version counted days on which 또박이 was hardly seen.
            .putString("tipDate", s.tipDay)
            .putString("lastTip", s.lastTip)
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
