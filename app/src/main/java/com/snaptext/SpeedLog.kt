package com.snaptext

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** The steps between pressing the shutter and seeing the text, in order. */
enum class ShotStage(val label: String) {
    SHOOT("찍기"),
    WAIT("앞 사진 기다리기"),
    PAGE("종이 찾아 펴기"),
    READ("글자 읽기"),
    RECHECK("다시 확인하기"),
    HANDWRITING("손글씨 읽기"),
    SHOW("결과 띄우기"),
}

/** Follows one photo from the shutter on. Each [lap] ends a stage; a stage may be ended more than once. */
class ShotClock(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val start = now()
    private var last = start
    private val spent = LongArray(ShotStage.entries.size)
    private var shown: ShotTime? = null
    private var used = false

    @Synchronized
    fun lap(stage: ShotStage) {
        if (shown != null) return
        val t = now()
        spent[stage.ordinal] += t - last
        last = t
    }

    /** The text is on screen (or copied, when nothing is shown). Null when that was already so. */
    @Synchronized
    fun shown(): ShotTime? {
        if (shown != null) return null
        lap(ShotStage.SHOW)
        return ShotTime(spent.toList()).also { shown = it }
    }

    /** The text was copied or sent for the first time; how long after the shutter that was. */
    @Synchronized
    fun used(): Long? {
        if (used || shown == null) return null
        used = true
        return now() - start
    }
}

/** How long each [ShotStage] of one photo took. Times only: nothing about what was in the photo. */
data class ShotTime(val stages: List<Long>, val usedAfter: Long? = null) {
    val total: Long get() = stages.sum()
}

class SpeedSummary(
    val shots: Int,
    /** The one in the middle, so a single slow photo does not colour the picture. */
    val typical: Long,
    val slowest: Long,
    /** Shots within [SpeedLog.GOAL_MS]. */
    val inGoal: Int,
    /** The average per stage; stages too short to notice are left out. */
    val stages: List<Pair<ShotStage, Long>>,
    val typicalUse: Long?,
)

/** The times of the last photos, kept on the phone only. */
class SpeedLog private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("speed", Context.MODE_PRIVATE)
    private val _shots = MutableStateFlow(decode(prefs.getString("shots", null).orEmpty()))
    val shots: StateFlow<List<ShotTime>> = _shots

    @Synchronized
    private fun set(list: List<ShotTime>) {
        _shots.value = list
        prefs.edit().putString("shots", encode(list)).apply()
    }

    fun shown(clock: ShotClock) {
        clock.shown()?.let { time -> synchronized(this) { set((_shots.value + time).takeLast(KEEP)) } }
    }

    /** Belongs to the newest photo: only that one can be on screen. */
    fun used(clock: ShotClock) {
        val after = clock.used() ?: return
        synchronized(this) {
            val list = _shots.value
            if (list.isNotEmpty()) set(list.dropLast(1) + list.last().copy(usedAfter = after))
        }
    }

    fun clear() = set(emptyList())

    companion object {
        const val GOAL_MS = 3_000L
        const val KEEP = 50

        internal fun encode(list: List<ShotTime>) =
            list.joinToString("\n") { it.stages.joinToString(",") + "|" + (it.usedAfter ?: "") }

        internal fun decode(text: String): List<ShotTime> = text.lines().mapNotNull { line ->
            val stages = line.substringBefore('|').split(',').map { it.toLongOrNull() ?: return@mapNotNull null }
            if (stages.size != ShotStage.entries.size) null else ShotTime(stages, line.substringAfter('|', "").toLongOrNull())
        }

        fun summary(shots: List<ShotTime>): SpeedSummary? {
            if (shots.isEmpty()) return null
            return SpeedSummary(
                shots = shots.size,
                typical = median(shots.map { it.total }),
                slowest = shots.maxOf { it.total },
                inGoal = shots.count { it.total <= GOAL_MS },
                stages = ShotStage.entries.map { s -> s to shots.sumOf { it.stages[s.ordinal] } / shots.size }.filter { it.second >= 10 },
                typicalUse = shots.mapNotNull { it.usedAfter }.takeIf { it.isNotEmpty() }?.let(::median),
            )
        }

        private fun median(values: List<Long>): Long {
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        }

        fun seconds(ms: Long): String = String.format(Locale.US, "%.1f초", ms / 1000.0)

        /** Short stages read better in thousandths. */
        fun stageTime(ms: Long): String = if (ms < 1000) "0.%02d초".format(ms / 10) else seconds(ms)

        /** The summary as plain text, to pass on. */
        fun report(s: SpeedSummary): String = buildString {
            append("스냅텍스트 읽기 속도 (최근 ${s.shots}장)\n")
            append("보통 ${seconds(s.typical)}, 가장 느릴 때 ${seconds(s.slowest)}, 3초 안에 ${s.inGoal}장\n")
            s.stages.forEach { (stage, ms) -> append("${stage.label} ${ms}ms\n") }
            s.typicalUse?.let { append("찍고 나서 복사·공유까지 ${seconds(it)}\n") }
        }.trim()

        @Volatile private var instance: SpeedLog? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: SpeedLog(context.applicationContext).also { instance = it }
        }
    }
}
