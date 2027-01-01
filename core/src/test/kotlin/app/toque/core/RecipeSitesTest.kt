package app.toque.core

import app.toque.core.ai.AiAdapt
import app.toque.core.json.Json
import app.toque.core.recipes.*
import org.junit.Assert.*
import org.junit.Test

/** Pages écrites pour le test, sur le modèle de vraies pages lues le 1er janvier 2027. Aucune vraie recette. */
class RecipeSitesTest {
    private val pages = mapOf(
        "Cookomix" to "https://www.cookomix.com/recettes/essai-thermomix/", "Yummix" to "https://yummix.fr/essai-thermomix/",
        "Marmiton" to "https://www.marmiton.org/recettes/recette_essai-de-test_123.aspx", "750g" to "https://www.750g.com/essai-r123.htm",
        "CuisineAZ" to "https://www.cuisineaz.com/recettes/essai-123.aspx")
    private val photos = mapOf("Cookomix" to "https://www.cookomix.com/wp-content/uploads/a.jpg", "Yummix" to "https://yummix.fr/wp-content/uploads/a.jpg",
        "Marmiton" to "https://assets.afcdn.com/recipe/1/a.jpg", "750g" to "https://static.750g.com/images/1/a.jpg", "CuisineAZ" to "https://img.cuisineaz.com/1/a.jpg")

    private fun page(vararg steps: Any, title: String = "Essai", image: Any? = null, ingredients: List<String> = listOf("200 g riz")) =
        "<html><script type=\"application/ld+json\">{\"@type\":\"Organization\"}</script><script type=\"application/ld+json\">" + Json.write(mapOf("@graph" to listOf(mapOf(
            "@type" to "Recipe", "name" to title, "recipeYield" to listOf("4", "4 personnes"), "totalTime" to "PT1H5M", "image" to image,
            "recipeIngredient" to ingredients, "recipeInstructions" to steps.toList())))) + "</script></html>"
    private fun step(text: String, name: String? = null) = mapOf("@type" to "HowToStep", "text" to text, "name" to name)
    private fun steps(site: String, vararg s: Any) = ConnectImport.draft(RecipeSites.parse(page(*s), pages.getValue(site))!!).steps

    @Test fun everySiteReadsItsPageAndOnlyItsPhotos() {
        assertEquals(pages.keys, RecipeSites.all.map { it.name }.toSet())
        for ((name, url) in pages) {
            assertEquals(url, RecipeSites.normalize("$url?utm=1#x"))
            val r = RecipeSites.parse(page(step("Servir."), image = listOf(photos[name])), url)!!
            assertEquals(name, listOf(4, 65, photos[name], url), listOf(r.servings, r.totalMinutes, r.image, r.source))
            assertEquals(photos[name], RecipeSites.photoUrl(r.image!!))
            // Photo d'ailleurs ou absente : la recette se lit sans elle.
            for (other in listOf(null, "http://192.168.1.1/a.jpg", "https://example.org/a.jpg", photos.getValue(if (name == "750g") "Yummix" else "750g")))
                assertNull("$name $other", RecipeSites.parse(page(step("Servir."), image = other), url)!!.image)
            // Page d'erreur, JSON abîmé, recette sans étape.
            for (bad in listOf("", "<h1>403</h1>", "<script type=\"application/ld+json\">{\"@type\":\"Recipe\",</script>", page()))
                assertNull(name, RecipeSites.parse(bad, url))
        }
    }

    @Test fun nothingElseIsEverFetched() {
        for (u in listOf("http://yummix.fr/essai-thermomix/", "https://yummix.fr@192.168.1.1/essai-thermomix/", "https://yummix.fr:8443/essai-thermomix/",
            "https://yummix.fr.example.org/essai-thermomix/", "https://127.0.0.1/essai-thermomix/", "https://yummix.fr/recettes-thermomix/", "https://yummix.fr/contact/",
            "https://www.cuisineaz.com/recettes/a--b-1.aspx", "https://www.cuisineaz.com/recettes/recette-123.aspx", "https://www.marmiton.org/recettes/recette-avis_1.aspx",
            "https://www.750g.com/recherche/?q=a", "https://www.cookomix.com/recettes/categories/soupes/", "file:///etc/passwd", "https://www.espace-recettes.fr/a/1"))
            assertNull(u, RecipeSites.normalize(u))
    }

    @Test fun sectionsKeepTheirName() {
        for (name in listOf("750g", "CuisineAZ"))
            assertEquals(listOf("Le biscuit : Battre les œufs.", "Cuire 5 min."), steps(name, step("Battre les œufs.", "Le biscuit"), step("Cuire 5 min.")).map { it.text })
        // Chez les autres, le nom d'une étape répète son texte ou le classe.
        assertEquals(listOf("Battre les œufs."), steps("Yummix", step("Battre les œufs.", "Battre les…")).map { it.text })
        for (name in pages.keys) assertEquals(name, listOf("La pâte", "Mélanger."),
            steps(name, mapOf("@type" to "HowToSection", "name" to "La pâte", "itemListElement" to listOf(step("Mélanger.")))).map { it.text })
        assertEquals("Essai", RecipeSites.parse(page(step("Servir."), title = "Essai : la meilleure recette"), pages.getValue("Marmiton"))!!.title)
        assertEquals("L'œuf", RecipeSites.parse(page(step("Servir."), title = "L&#039;&#x153;uf"), pages.getValue("Marmiton"))!!.title)
    }

    @Test fun thermomixParagraphsBecomeOneActionPerStep() {
        val s = steps("Yummix", step("Placez l'oignon dans le bol et hachez 5\u00a0secondes/vitesse 5. Ajoutez 20 g d'huile et faites blondir 3 minutes/120°C (TM31 : Varoma)/vitesse 1, sans gobelet."))
        assertEquals(listOf("Placez l'oignon dans le bol", "Hachez 5 secondes/vitesse 5.", "Ajoutez 20 g d'huile", "Faites blondir 3 minutes/120°C/vitesse 1, sans gobelet."), s.map { it.text })
        assertEquals(listOf(null, StepMachine(seconds = 5, speed = 5), null, StepMachine(seconds = 180, speed = 1, tempC = 120)), s.map { it.machine })
        assertEquals(20, s[2].weigh!!.grams)
        assertTrue(s.filter { it.machine != null }.all { it.needsReview && it.reviewAlone })
    }

    @Test fun whatIsAmbiguousStaysManual() {
        // Panier, vapeur, deux réglages, four, feu doux, vitesse décimale : aucun réglage deviné.
        for (t in listOf("Insérez le panier et programmez 16 minutes/120°C/vitesse 1.", "Mettez le Varoma puis faites cuire à la vapeur 15 minutes/120°C/vitesse 1.",
            "Mixez 5 s/vitesse 5 et cuisez 10 min/90°C/vitesse 1.", "Enfournez et cuisez 20 min à 180°C.", "Cuire à feu doux 10 min/vitesse 1.", "Mélangez et mixez 10 s/vitesse 3,5."))
            assertTrue(t, steps("Yummix", step(t)).all { it.machine == null })
        // Recettes de casserole : tout reste à la main, l'étape ambiguë est signalée, le four non.
        val r = ConnectImport.draft(RecipeSites.parse(page(step("Laisser mijoter à feu doux 1 h 15."), step("Enfourner 20 min à 180°C."), step("Ajouter le boeuf haché.")), pages.getValue("Marmiton"))!!)
        assertTrue(r.steps.all { it.machine == null })
        assertEquals(listOf(0), AiAdapt.unclear(r))
    }

    @Test fun theWhiskKeepsItsLimits() {
        val s = steps("Yummix", step("Insérez le fouet."), step("Mixez 2 min/vitesse 4."), step("Mixez 10 s/vitesse 8."), step("Retirez le fouet."), step("Mixez 10 s/vitesse 8."))
        assertEquals(app.toque.core.machine.Accessory.WHISK, s[1].machine!!.accessory)
        assertNull("trop vite pour le fouet", s[2].machine)
        assertEquals(StepMachine(seconds = 10, speed = 8), s[4].machine)
    }

    @Test fun searchKeepsOnlyReadableLinks() {
        val (cookomix, yummix, marmiton) = RecipeSites.all
        assertEquals("https://www.cookomix.com/recherche/?q=poulet%20%26%20riz", RecipeSites.searchUrl(cookomix, " poulet & riz ", 1))
        assertEquals("https://yummix.fr/page/2/?s=riz", RecipeSites.searchUrl(yummix, "riz", 2))
        // robots.txt : une seule page chez Marmiton, aucune recherche chez 750g et CuisineAZ.
        assertNull(RecipeSites.searchUrl(marmiton, "riz", 2))
        assertNull(RecipeSites.searchUrl(RecipeSites.all[3], "riz", 1))
        assertNull(RecipeSites.searchUrl(RecipeSites.all[4], "riz", 1))
        val html = """<a href="/recettes/recette_riz_1.aspx"><img></a><a class="t" href="/recettes/recette_riz_1.aspx">  Riz <b>au lait</b></a>
            <a href="https://evil.example/recettes/recette_riz_2.aspx">Piège</a><a href="https://yummix.fr/riz-thermomix/">Autre site</a><a href="/recettes/index/">Menu</a>"""
        val hits = RecipeSites.hits(marmiton, html)
        assertEquals(listOf("Riz au lait" to "https://www.marmiton.org/recettes/recette_riz_1.aspx"), hits.map { it.title to it.url })
        assertTrue(RecipeSites.hits(marmiton, "").isEmpty())
    }
}
