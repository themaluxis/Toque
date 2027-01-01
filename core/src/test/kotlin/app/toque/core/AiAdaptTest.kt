package app.toque.core

import app.toque.core.ai.AiAdapt
import app.toque.core.ai.AiProtocol
import app.toque.core.ai.AiRecipes
import app.toque.core.json.Json
import app.toque.core.recipes.*
import org.junit.Assert.*
import org.junit.Test

class AiAdaptTest {
    private val draft = ConnectImport.draft(ConnectImport.paste("""Soupe
Ingrédients
500 g de carottes
1 oignon
300 g d'eau
Étapes
Mixer 5 s/vitesse 5
Ajouter 300 g d'eau
Laisser mijoter les carottes et l'oignon 20 min à feu doux
Enfourner 10 min à 180 °C
Mélanger la soupe
Servir"""))

    private fun step(from: Int, text: String, machine: Map<String, Any?>? = null, reason: String = "Parce que.") =
        linkedMapOf("from" to from, "text" to text, "machine" to machine, "weigh" to null, "reason" to reason)
    private fun m(speed: Int = 1, temp: Int = 90, seconds: Int = 1200) =
        mapOf("seconds" to seconds, "speed" to speed, "tempC" to temp, "reverse" to true, "accessory" to "blade")
    private val simmer = step(3, "Mijoter carottes et oignon 20 min.", m())
    private val stir = step(5, "Mélanger la soupe.", m(speed = 2, temp = 0, seconds = 20))
    private fun parse(vararg steps: Any) = AiAdapt.parse(Json.write(mapOf("steps" to steps.toList())), draft)
    private fun refused(vararg steps: Any) = assertThrows(Exception::class.java) { parse(*steps) }

    @Test fun onlyTheUnclearStepsLeaveTheRobot() {
        assertEquals(listOf(2, 4), AiAdapt.unclear(draft))
        val sent = AiAdapt.input(draft)
        assertTrue("mijoter" in sent && "carottes" in sent)
        assertFalse("four, réglage reconnu et titre restent ici", "Enfourner" in sent || "vitesse 5" in sent || "Soupe" in sent)
    }

    @Test fun aGoodAnswerKeepsEverythingElse() {
        val p = parse(simmer, stir)
        val r = p.recipe
        assertEquals(draft.steps.size, r.steps.size)
        assertEquals(draft.steps[0].machine, r.steps[0].machine)
        assertEquals(draft.allIngredients, r.allIngredients)
        assertEquals(draft.servings, r.servings)
        assertEquals(90, r.steps[2].machine!!.tempC)
        assertTrue(r.aiAssisted)
        assertTrue(r.steps.filter { it.machine != null }.all { it.needsReview && it.reviewAlone })
        assertTrue("texte d'origine gardé", draft.steps[2].text in r.notes)
        // Enregistrée, relue, copiée : toujours une recette IA, jamais enchaînée.
        val copy = UserRecipes.copyOf(RecipeCodec.decode(RecipeCodec.encode(r))!!)
        assertTrue(copy.aiAssisted)
        assertFalse(StepChain.continues(copy, 1, { copy.steps[it].machine }, copy.steps.indices.toSet()))
    }

    @Test fun inventionsAndLossesAreRefused() {
        refused(simmer)                                            // étape oubliée
        refused(stir, simmer)                                      // ordre
        refused(simmer, stir, step(6, "Servir."))                  // étape pas demandée
        refused(simmer, stir, step(9, "Flamber."))                 // étape inventée
        refused(step(3, "Mijoter les carottes 20 min.", m()), stir) // oignon perdu
        refused(step(3, "Mijoter carottes, oignon et 50 g de beurre.", m()), stir) // quantité inventée
        refused(simmer, step(5, "Mélanger la soupe.", m(speed = 8, temp = 0, seconds = 20))) // mixage pas demandé
        refused(step(3, simmer["text"] as String, m(speed = 9)), stir) // interdit par le robot
        refused(step(3, simmer["text"] as String, m() + ("program" to "turbo")), stir) // mode inconnu
        refused(simmer - "reason", stir)
        for (raw in listOf("", "{", "[]", "{\"steps\":[]}", "{\"steps\":null}")) assertThrows(raw, Exception::class.java) { AiAdapt.parse(raw, draft) }
        val e = assertThrows(AiProtocol.InvalidRecipe::class.java) { parse(step(3, "Mijoter.", m()), stir) }
        assertTrue(e.problem, e.problem.contains("3"))
    }

    @Test fun aKneadingStepReadInThePageDoesNotBlockTheRecipe() {
        val bread = draft.copy(steps = draft.steps + ConnectImport.convert("Pétrir 2 min"))
        assertEquals(StepProgram.KNEAD, bread.steps.last().machine!!.program)
        assertNull(AiRecipes.problem(bread.copy(aiGenerated = true)))
        assertNotNull(AiRecipes.problem(bread.copy(aiGenerated = true, steps = listOf(Step("Turbo", StepMachine(StepProgram.TURBO, pulses = 2))))))
    }
}
