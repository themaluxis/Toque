package app.toque.core

import app.toque.core.recipes.*
import org.junit.Assert.*
import org.junit.Test

class ConnectImportTest {
    @Test fun page() {
        val page = """<script type="application/ld+json">{"@graph":[{"@type":"Recipe","name":"Soupe","recipeIngredient":["Sel - 1/2 gramme"],"recipeInstructions":[{"name":"Bouillon","itemListElement":[{"text":"Cuire 5 min/100°C/vitesse 1"}]}]}]}</script>"""
        val r = ConnectImport.draft(Cookomix.parse(page,"https://www.cookomix.com/recettes/test/")!!)
        assertEquals("Bouillon", r.steps.first().text)
        assertEquals(300, r.steps.last().machine!!.seconds)
        assertTrue(r.steps.last().needsReview && r.steps.last().reviewAlone)
        assertTrue(r.allIngredients.first().display.contains("1/2"))
        assertNull(Cookomix.normalize("https://www.cookomix.com@localhost/recettes/test/"))
    }

    @Test fun paste() {
        val r = ConnectImport.draft(ConnectImport.paste("Pain\nIngrédients\n200 g farine\nÉtapes\nAjouter 200 g de farine\nMixer 10 s/vit. 3\nServir"))
        assertEquals(200, r.steps.first().weigh!!.grams)
        assertEquals(3, r.steps[1].machine!!.speed)
        assertNull(r.steps.last().machine)
    }

    @Test fun offlineRoundTripKeepsUnsupportedStepsManual() {
        val link = Cookomix.normalize("https://cookomix.com/recettes/test?src=share#tab")!!
        assertEquals("https://www.cookomix.com/recettes/test/", link)
        val raw = Cookomix.Imported("Test", 2, 15, listOf("1,5 kg de pommes"),
            listOf("Ajouter 100 g de pommes", "Mixer 10 s/vit. 3", "5 min/Varoma/vitesse 1"), null, link)
        val draft = ConnectImport.draft(raw)
        assertEquals(draft.id, ConnectImport.draft(raw.copy(title = "Autre titre")).id)
        assertTrue(UserRecipes.isUser(draft.id))
        assertNull(RecipeRules.check(draft))
        val saved = RecipeCodec.decode(RecipeCodec.encode(draft))!!
        assertEquals(link, saved.notes)
        assertEquals(100, saved.steps.first().weigh!!.grams)
        assertTrue(saved.steps[1].needsReview && saved.steps[1].reviewAlone)
        assertEquals(raw.steps.last(), saved.steps.last().text)
        assertNull(saved.steps.last().machine)
    }

    @Test fun noGuess() {
        for (text in listOf("10 min/40°C/vitesse 1", "5 min/90°C/vitesse 10", "15 s/vitesse 2,5",
            "Turbo", "Varoma 15 min", "2 min/vit. cuillère", "Sous-vide 2 h", "1 min/vit 3 puis 10 s/vit 5")) {
            assertNull(text, ConnectImport.convert(text).machine)
        }
        assertNull(ConnectImport.convert("Ajouter 100 ml de lait").weigh)
    }
}
