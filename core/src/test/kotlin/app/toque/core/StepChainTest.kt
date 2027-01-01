package app.toque.core

import app.toque.core.machine.Accessory
import app.toque.core.recipes.Recipe
import app.toque.core.recipes.Step
import app.toque.core.recipes.StepChain
import app.toque.core.recipes.StepMachine
import app.toque.core.recipes.StepProgram
import app.toque.core.recipes.Weigh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepChainTest {
    private fun m(speed: Int, tempC: Int = 0) = StepMachine(seconds = 60, speed = speed, tempC = tempC)
    private fun recipe(steps: List<Step>, ai: Boolean = false) = Recipe("perso-serie", "Série", steps = steps, aiGenerated = ai)

    private fun chains(prev: StepMachine, next: Step, reviewed: Set<Int> = emptySet(), ai: Boolean = false): Boolean {
        val r = recipe(listOf(Step("Commencer.", prev), next), ai)
        return StepChain.continues(r, 1, { r.steps[it].machine }, reviewed)
    }

    private fun chains(prev: StepMachine, next: StepMachine) = chains(prev, Step("", next))

    @Test fun speedingUpPastThreeNeedsAPress() {
        assertTrue(chains(m(2), m(3)))
        assertTrue(chains(m(5), m(5)))
        assertTrue(chains(m(5), m(2)))
        assertFalse(chains(m(2), m(4)))
        assertFalse(chains(m(4), m(5)))
    }

    @Test fun heatingMoreNeedsAPress() {
        assertTrue(chains(m(1, 100), m(2, 100)))
        assertTrue(chains(m(1, 100), m(2, 90)))
        assertTrue(chains(m(1, 100), m(2)))
        assertFalse(chains(m(1, 90), m(1, 100)))
        assertFalse(chains(m(2), m(2, 37)))
    }

    /** Les programmes comptent avec leurs phases réelles, pas avec les champs de l'étape. */
    @Test fun programsCountWithTheirRealPhases() {
        val knead = StepMachine(StepProgram.KNEAD, 60)
        val steam = StepMachine(StepProgram.STEAM, 600)
        val toast = StepMachine(StepProgram.TOAST, 300)
        assertFalse(chains(m(2), knead))
        assertTrue(chains(m(4), knead))
        assertFalse(chains(knead, m(5)))
        assertFalse(chains(m(1, 100), steam))
        assertFalse(chains(steam, toast))
        assertTrue(chains(toast, steam))
        // Rissoler alterne vitesse 1 et arrêt de la lame.
        assertFalse(chains(toast, m(4)))
    }

    @Test fun aSettingToReviewIsNeverChained() {
        for (alone in listOf(true, false)) {
            val s = Step("", m(2), needsReview = true, reviewAlone = alone)
            assertFalse(chains(m(2), s))
            assertFalse(chains(m(2), s, reviewed = setOf(0)))
            assertTrue(chains(m(2), s, reviewed = setOf(1)))
        }
    }

    @Test fun exclusionsAreKept() {
        val a = m(2)
        assertTrue(chains(a, Step(a.summary, a)))
        assertFalse(chains(a, Step("Ajouter le lait.", a)))
        assertFalse(chains(a, Step("", a, Weigh("lait", 200))))
        assertFalse(chains(a, Step("", a), ai = true))
        assertFalse(chains(a, a.copy(accessory = Accessory.WHISK)))
        val turbo = StepMachine(StepProgram.TURBO, pulses = 3)
        assertFalse(chains(a, turbo))
        assertFalse(chains(turbo, a))
        // Température absente de la machine, avant ou après.
        assertFalse(chains(a, m(2, 42)))
        assertFalse(chains(m(2, 42), a))
        assertFalse(StepChain.continues(recipe(listOf(Step("Couper."), Step("", a))), 1, { if (it == 1) a else null }, emptySet()))
    }

    /** Série de trois : chaque étape est jugée sur la précédente, et le réglage adopté remplace celui de la recette. */
    @Test fun aSeriesOfThreeAndAnAdoptedSetting() {
        val steps = listOf(Step("Cuire.", m(1, 100)), Step("", m(2, 100)), Step("", m(4, 100), needsReview = true))
        val r = recipe(steps)
        fun chained(machine: (Int) -> StepMachine?, reviewed: Set<Int>) = (1..2).map { StepChain.continues(r, it, machine, reviewed) }
        assertEquals("vitesse 4 en chauffe : refusée", listOf(true, false), chained({ steps[it].machine }, setOf(2)))
        val adopted = { i: Int -> if (i == 2) m(3, 100) else steps[i].machine }
        assertEquals(listOf(true, false), chained(adopted, emptySet()))
        assertEquals(listOf(true, true), chained(adopted, setOf(2)))
    }
}
