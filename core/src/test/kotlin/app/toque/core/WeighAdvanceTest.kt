package app.toque.core

import app.toque.core.machine.*
import app.toque.core.recipes.WeighAdvance
import org.junit.Assert.*
import org.junit.Test

class WeighAdvanceTest {
    private val zero = Snapshot(link = LinkState.READY, hasSample = true, scaleState = "normal", scaleStable = true)
    private val full = zero.copy(weightG = 100)

    @Test fun consecutiveIngredients() {
        val gate = WeighAdvance()
        for (i in 0L..2L) {
            val t = i * 3000
            assertFalse(gate.accept(full, 100, t))
            assertFalse(gate.accept(zero, 100, t + 300))
            assertFalse(gate.accept(full, 100, t + 600))
            assertFalse(gate.accept(full, 100, t + 1400))
            assertTrue(gate.accept(full, 100, t + 2200))
        }
    }

    @Test fun interrupted() {
        for (bad in listOf(full.copy(motorOn=true), full.copy(heaterOn=true), full.copy(weightG=110),
            full.copy(scaleStable=false), full.copy(lidOpen=true), full.copy(bowlRemoved=true), full.copy(faultCode="link"))) {
            val gate = WeighAdvance()
            gate.accept(zero, 100, 0)
            gate.accept(full, 100, 300)
            assertFalse(gate.accept(bad, 100, 1100))
            assertFalse(gate.accept(full, 100, 1900))
            gate.reset()
            assertFalse(gate.accept(full, 100, 2200))
        }
    }
}
