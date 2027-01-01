package app.toque.core

import app.toque.core.recipes.*
import org.junit.Assert.*
import org.junit.Test

class ConnectImportTest {
    @Test fun page() {
        val page = """<script type="application/ld+json">{"@graph":[{"@type":"Recipe","name":"Soupe","recipeIngredient":["Sel - 1/2 gramme"],"recipeInstructions":[{"name":"Bouillon","itemListElement":[{"text":"Cuire 5 min/100°C/vitesse 1"}]}]}]}</script>"""
        val r = ConnectImport.draft(RecipeSites.parse(page,"https://www.cookomix.com/recettes/test/")!!)
        assertEquals("Bouillon", r.steps.first().text)
        assertEquals(300, r.steps.last().machine!!.seconds)
        assertTrue(r.steps.last().needsReview && r.steps.last().reviewAlone)
        assertTrue(r.allIngredients.first().display.contains("1/2"))
        assertNull(RecipeSites.normalize("https://www.cookomix.com@localhost/recettes/test/"))
    }

    @Test fun paste() {
        val r = ConnectImport.draft(ConnectImport.paste("Pain\nIngrédients\n200 g farine\nÉtapes\nAjouter 200 g de farine\nMixer 10 s/vit. 3\nServir"))
        assertEquals(200, r.steps.first().weigh!!.grams)
        assertEquals(3, r.steps[1].machine!!.speed)
        assertNull(r.steps.last().machine)
    }

    @Test fun offlineRoundTripKeepsUnsupportedStepsManual() {
        val link = RecipeSites.normalize("https://cookomix.com/recettes/test?src=share#tab")!!
        assertEquals("https://www.cookomix.com/recettes/test/", link)
        val raw = RecipeSites.Imported("Test", 2, 15, listOf("1,5 kg de pommes"),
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
            "Turbo", "Varoma 15 min", "Cuire 10 min/Varoma/vitesse cuillère", "Cuire 7 min/90°C/vitesse 3.5", "Pulvériser", "Sous-vide 2 h", "1 min/vit 3 puis 10 s/vit 5")) {
            assertNull(text, ConnectImport.convert(text).machine)
        }
        assertNull(ConnectImport.convert("Ajouter 100 ml de lait").weigh)
    }

    @Test fun thermomixWords() {
        assertEquals(StepMachine(seconds = 1080, speed = 1, tempC = 90, reverse = true),
            ConnectImport.convert("Cuire 18 min/90°C/Vitesse Cuillère.").machine)
        assertEquals(StepMachine(seconds = 30, speed = 1, reverse = true), ConnectImport.convert("Remuer 30 sec/Vitesse Cuillère.").machine)
        assertEquals(StepMachine(seconds = 10, speed = 10), ConnectImport.convert("Pulvériser 10 sec/vitesse 10.").machine)
        assertEquals(StepMachine(seconds = 330, speed = 1, tempC = 120), ConnectImport.convert("Rissoler 5 min 30 sec/120°C/vitesse 1.").machine)
        assertEquals(StepMachine(StepProgram.KNEAD, 60), ConnectImport.convert("Mélanger 1 min/vitesse pétrin.").machine)
        for (text in listOf("Cuire 18 min/90°C/Vitesse Cuillère.", "Pulvériser 10 sec/vitesse 10."))
            assertTrue(ConnectImport.convert(text).let { it.needsReview && it.reviewAlone })
    }

    /** Vapeur : lame immobile à 120 °C. Jamais sans le panier sur le bol, sinon le contenu brûlerait à sec. */
    @Test fun varomaIsSteamOnlyWithTheBasketOn() {
        val steps = ConnectImport.convertAll(listOf(
            "Ajouter 15 grammes d'huile d'olive dans le bol du Thermomix.", "Cuire 5 min/Varoma/vitesse 1.",
            "Mettre 500 grammes d'eau dans le bol du Thermomix.", "Ajouter le Varoma.", "Cuire 20 min/Varoma/vitesse 1.",
            "Retirer le Varoma.", "Cuire 5 min/Varoma/Vitesse Cuillère.",
            "Cuire 5 min/Varoma/Vitesse CuillèreAjouter 45 grammes de cassonade.", "Cuire 5 min/Varoma/vitesse 1."))
        assertEquals(StepMachine(StepProgram.STEAM, 1200), steps[4].machine)
        assertTrue(steps[4].needsReview && steps[4].reviewAlone)
        assertEquals(1, steps.count { it.machine != null })
        // Trop peu de liquide, ou bol vidé entre-temps : manuel.
        for (before in listOf(listOf("Ajouter 100 grammes de vin blanc dans le bol.", "Ajouter 80 grammes d'eau dans le bol."),
            listOf("Ajouter 500 grammes d'eau dans le bol.", "Transvaser dans un récipient et réserver."), emptyList()))
            assertNull(ConnectImport.convertAll(before + "Ajouter le Varoma." + "Cuire 25 min/Varoma/vitesse 1.").last().machine)
        assertNotNull(ConnectImport.convertAll(listOf("Ajouter 250 grammes de vin blanc dans le bol.", "Ajouter 550 grammes d'eau dans le bol.",
            "Ajouter le Varoma.", "Cuire 20 min/Varoma/vitesse 1.")).last().machine)
    }

    @Test fun weighOnlyInTheBowl() {
        for (where in listOf("dans un saladier", "dans une casserole d'eau", "dans le Varoma", "sur votre plan de travail", "dans un récipient"))
            assertNull(where, ConnectImport.convert("Mettre 400 grammes de riz $where dans le bol du Thermomix.").weigh)
        assertEquals(400, ConnectImport.convert("Mettre 400 grammes de riz dans le bol du Thermomix.").weigh!!.grams)
    }

    @Test fun photoAddress() {
        val base = "https://www.cookomix.com/wp-content/uploads/2017/01/"
        assertEquals(base + "effiloch%C3%A9-800x600.jpg", RecipeSites.photoUrl(base + "effiloché-800x600.jpg"))
        assertEquals(base + "riz.jpg", RecipeSites.photoUrl(base + "riz.jpg"))
        assertNull(RecipeSites.photoUrl("https://example.org/wp-content/uploads/riz.jpg"))
        assertNull(RecipeSites.photoUrl(base + "riz.jpg?x=1"))
    }
}
