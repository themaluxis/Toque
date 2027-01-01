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

    @Test fun quantitiesAndDurationsStayThoseOfTheRecipe() {
        fun accepted(original: String, text: String, vararg seconds: Int): Boolean {
            val d = ConnectImport.draft(ConnectImport.paste("Pain\nIngrédients\n1 kg de farine\n50 g de sucre\n100 g de beurre\nÉtapes\n$original\nServir"))
            assertEquals(original, listOf(0), AiAdapt.unclear(d))
            val steps = if (seconds.isEmpty()) listOf(step(1, text)) else seconds.map { step(1, text, m(seconds = it)) }
            return runCatching { AiAdapt.parse(Json.write(mapOf("steps" to steps)), d) }.isSuccess
        }
        val dough = "Mélanger 1 kg de farine 20 min à feu doux"
        assertTrue(accepted(dough, "Mélanger 1 kg de farine pendant 20 minutes.", 1200))
        assertTrue("même poids", accepted(dough, "Mélanger 1000 g de farine 20 min.", 1200))
        assertFalse("unité", accepted(dough, "Mélanger 1 g de farine 20 min.", 1200))
        assertFalse("durée", accepted(dough, "Mélanger 1 kg de farine 20 min.", 3600))
        assertFalse("durée oubliée", accepted(dough, "Mélanger 1 kg de farine."))
        assertFalse("inversées", accepted("Mélanger 50 g de sucre et 100 g de beurre", "Mélanger 100 g de sucre et 50 g de beurre.", 60))
        assertFalse("cuillère", accepted("Mélanger 2 c. à soupe de sucre", "Mélanger 2 c. à café de sucre.", 60))
        assertTrue(accepted("Mélanger 2 c. à soupe de sucre", "Mélanger 2 cuillères à soupe de sucre.", 60))
        assertFalse("nombre", accepted("Mélanger 3 œufs", "Mélanger 2 œufs.", 60))
        assertTrue(accepted("Mélanger 1 œuf à vitesse 3-4, 90 °C", "Mélanger l'œuf à 90 °C.", 60))
        assertTrue("intervalle", accepted("Cuire 20 à 25 min", "Cuire 20 à 25 min.", 1320))
        assertTrue(accepted("Cuire 1 h 30 à feu doux", "Cuire 1 h 30.", 2700, 2700))
        assertTrue("remuer toutes les 5 min n'est pas la durée", accepted("Cuire 20 min en remuant toutes les 5 min", "Cuire 20 min, remuer toutes les 5 min.", 1200))
        assertTrue("le poids suivant n'est pas des secondes", accepted("Cuire 10 min 50 g de sucre", "Cuire 50 g de sucre 10 min.", 600))
    }

    @Test fun aKneadingStepReadInThePageDoesNotBlockTheRecipe() {
        val bread = draft.copy(steps = draft.steps + ConnectImport.convert("Pétrir 2 min"))
        assertEquals(StepProgram.KNEAD, bread.steps.last().machine!!.program)
        assertNull(AiRecipes.problem(bread.copy(aiGenerated = true)))
        assertNotNull(AiRecipes.problem(bread.copy(aiGenerated = true, steps = listOf(Step("Turbo", StepMachine(StepProgram.TURBO, pulses = 2))))))
    }
}
