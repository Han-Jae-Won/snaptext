package com.snaptext

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Everything the ··· menu of a result or a record can do, in the order it is listed. */
enum class Tool(val label: String, val group: Group) {
    LANGUAGE("영문으로 다시 읽기", Group.READ),
    HANDWRITING("손글씨로 다시 읽기", Group.READ),
    ORIGINAL("자르기 전 사진으로 읽기", Group.READ),
    SELECT("전체 선택", Group.READ),
    TRANSLATE("번역", Group.TEXT),
    SPEAK("소리로 읽기", Group.TEXT),
    TAGS("# 태그만 뽑기", Group.TEXT),
    NOUNS("명사만 뽑기", Group.TEXT),
    AMOUNTS("금액 계산", Group.TEXT),
    COMPARE("바뀐 곳 찾기", Group.TEXT),
    REDACT("개인정보 가리기", Group.PHOTO),
    PHOTO_TRANSLATION("사진 위에 번역", Group.PHOTO),
    SIGNATURE("서명 이미지", Group.PHOTO),
    BOARD("칠판 정리", Group.PHOTO),
    TABLE("표로 복사 (엑셀용)", Group.SAVE),
    FILE("파일로 저장", Group.SAVE),
    PHOTO("사진 저장", Group.SAVE),
    QUOTES("책 문장 모으기", Group.COLLECT),
    RECEIPT("가계부에 적기", Group.COLLECT),
    QUIZ("퀴즈 카드", Group.COLLECT),
    COUPON("쿠폰 지킴이", Group.COLLECT),
    ;

    enum class Group(val label: String) {
        READ("다시 읽기"),
        TEXT("글"),
        PHOTO("사진"),
        SAVE("내보내기"),
        COLLECT("모으기"),
    }
}

/** Counts which tools are used, on the phone only, so the short menu can hold the usual ones. */
class ToolUse private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("tool_use", Context.MODE_PRIVATE)
    private val _counts = MutableStateFlow(Tool.entries.associateWith { prefs.getInt(it.name, 0) }.filterValues { it > 0 })
    val counts: StateFlow<Map<Tool, Int>> = _counts

    @Synchronized
    fun used(tool: Tool) {
        val n = (_counts.value[tool] ?: 0) + 1
        _counts.value += tool to n
        prefs.edit().putInt(tool.name, n).apply()
    }

    @Synchronized
    fun clear() {
        _counts.value = emptyMap()
        prefs.edit().clear().apply()
    }

    companion object {
        /** How many tools the short menu shows. */
        const val FRONT = 4
        /** One try does not make a habit. */
        private const val HABIT = 2
        private val usual = listOf(Tool.TRANSLATE, Tool.FILE, Tool.TABLE, Tool.REDACT)

        /**
         * The tools for the short menu, out of those [available] now: the most used ones, then the usual ones.
         * They keep the order of [Tool], so an item does not jump about as the counts change.
         */
        fun front(available: Collection<Tool>, counts: Map<Tool, Int>): List<Tool> {
            val habits = available.filter { (counts[it] ?: 0) >= HABIT }.sortedByDescending { counts[it] }
            return (habits + usual.filter { it in available } + available).distinct().take(FRONT).sorted()
        }

        @Volatile private var instance: ToolUse? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: ToolUse(context.applicationContext).also { instance = it }
        }
    }
}
