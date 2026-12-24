package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedLogTest {
    private fun time(vararg spent: Pair<ShotStage, Long>, used: Long? = null) =
        ShotTime(ShotStage.entries.map { s -> spent.toMap()[s] ?: 0L }, used)

    @Test
    fun clockAddsUpTheStagesAndEndsOnce() {
        var now = 1_000L
        val clock = ShotClock { now }
        now = 1_300; clock.lap(ShotStage.SHOOT)
        now = 1_800; clock.lap(ShotStage.READ)
        assertNull("nothing can be used before it is shown", clock.used())
        now = 1_850
        val t = clock.shown()!!
        assertEquals(850L, t.total)
        assertEquals(300L, t.stages[ShotStage.SHOOT.ordinal])
        assertEquals(50L, t.stages[ShotStage.SHOW.ordinal])
        // Reading again later does not change what was measured.
        now = 9_000; clock.lap(ShotStage.READ)
        assertNull(clock.shown())
        assertEquals(8_000L, clock.used())
        assertNull(clock.used())
    }

    @Test
    fun oneSlowPhotoDoesNotChangeTheTypicalTime() {
        val s = SpeedLog.summary(listOf(1_500L, 1_600L, 1_700L, 9_000L, 1_400L).map { time(ShotStage.READ to it) })!!
        assertEquals(1_600L, s.typical)
        assertEquals(9_000L, s.slowest)
        assertEquals(4, s.inGoal)
        assertEquals(listOf(ShotStage.READ), s.stages.map { it.first })
        assertNull(s.typicalUse)
        assertNull(SpeedLog.summary(emptyList()))
    }

    @Test
    fun survivesSavingAndSkipsBrokenLines() {
        val shots = listOf(time(ShotStage.SHOOT to 200, ShotStage.READ to 900, used = 4_000), time(ShotStage.READ to 700))
        val saved = SpeedLog.encode(shots)
        assertEquals(shots, SpeedLog.decode(saved))
        assertEquals(shots, SpeedLog.decode("1,2|\nabc\n$saved\n"))
        assertEquals(emptyList<ShotTime>(), SpeedLog.decode(""))
    }

    @Test
    fun reportHoldsOnlyTimes() {
        val report = SpeedLog.report(SpeedLog.summary(listOf(time(ShotStage.READ to 1_234, used = 2_500)))!!)
        assertTrue(report, "보통 1.2초" in report && "글자 읽기 1234ms" in report && "2.5초" in report)
        assertEquals("0.05초", SpeedLog.stageTime(54))
        assertEquals("1.2초", SpeedLog.stageTime(1_234))
    }
}
