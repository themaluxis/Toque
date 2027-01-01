package app.toque.core

import app.toque.core.machine.HeatWatch
import app.toque.core.machine.HeatWatch.Sign
import app.toque.core.machine.JobState
import app.toque.core.machine.Programs
import app.toque.core.protocol.Direction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Indicateurs de chauffe anormale, sur la base simulée seulement. Scénarios repris de davidcrte (39cbb3f). */
class HeatWatchTest {
    private val signs = ArrayList<Sign>()
    private fun bench() = Bench().ready().also { b -> b.c.heatObserver = { s, _, _ -> signs += s } }
    private fun Bench.cook(speed: Int, level: Int) { c.startJob(Programs.manual(speed, level, Direction.CLOCKWISE, 300_000)); step(2_000) }

    /** Observation : ni alerte, ni arrêt. */
    private fun Bench.stillRunning() { assertFalse(snap.hasFault); assertEquals(JobState.RUNNING, snap.state) }

    @Test fun heaterOnWithoutDemandIsSeenOncePerEpisode() {
        val b = bench()
        b.cook(3, 0)
        b.board.heaterStuck = true
        b.step(7_500)
        assertEquals(emptyList<Sign>(), signs)
        b.step(10_000)
        assertEquals(listOf(Sign.STRAY_HEAT), signs)
        b.stillRunning()
        b.board.heaterStuck = false
        b.step(500)
        b.board.heaterStuck = true
        b.step(9_000)
        assertEquals(listOf(Sign.STRAY_HEAT, Sign.STRAY_HEAT), signs)
    }

    @Test fun aHotBowlWithTheHeaterOffIsInertia() {
        val b = bench()
        b.cook(3, 0)
        b.board.measuredC = 110
        b.step(60_000)
        assertEquals(emptyList<Sign>(), signs)
    }

    @Test fun overshootCountsOnlyWhileRising() {
        val b = bench()
        b.cook(2, 13)
        b.board.measuredC = 125
        b.step(25_000)
        b.board.measuredC = 124
        b.step(25_000)
        assertEquals("stable ou en baisse", emptyList<Sign>(), signs)
        b.board.measuredC = 128
        b.step(11_000)
        assertEquals(listOf(Sign.OVERSHOOT), signs)
        b.stillRunning()
    }

    @Test fun theCeilingNeedsTwoSeconds() {
        val b = bench()
        b.board.measuredC = 149
        b.step(5_000)
        b.board.measuredC = 150
        b.step(1_500)
        assertEquals(emptyList<Sign>(), signs)
        b.step(1_000)
        assertEquals(listOf(Sign.CEILING), signs)
        assertFalse(b.snap.hasFault)
    }

    @Test fun lostSamplesRestartTheCount() {
        val b = bench()
        b.board.measuredC = 150
        b.step(1_500)
        b.board.silent = true
        b.step(2_000)
        b.board.silent = false
        b.step(1_500)
        assertEquals(emptyList<Sign>(), signs)
        b.step(1_000)
        assertEquals(listOf(Sign.CEILING), signs)
    }

    @Test fun aNewSettingRestartsTheCount() {
        val b = bench()
        b.cook(3, 0)
        b.board.heaterStuck = true
        b.step(5_000)
        b.c.adjust(temperatureLevel = 5)
        b.step(1_000)
        b.c.adjust(temperatureLevel = 0)
        b.step(7_000)
        assertEquals(emptyList<Sign>(), signs)
        b.step(2_000)
        assertEquals(listOf(Sign.STRAY_HEAT), signs)
    }
}
