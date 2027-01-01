package app.toque.core

import app.toque.core.companion.*
import app.toque.core.json.Json
import app.toque.core.recipes.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class WebPanelTest {
    @Test fun restrictedSession() {
        val f = HubFixture()
        val host = "192.168.1.12:8088"
        fun request(path: String, data: String = "", token: String = "", origin: String = "http://$host") =
            f.api.handle(HttpRequest(if (path == "/web") "GET" else "POST", path, emptyMap(),
                mapOf("origin" to origin, "host" to host, "authorization" to "Bearer $token", "x-toque" to "1"),
                data.toByteArray(), "192.168.1.10"))
        assertTrue(request("/web").body.toString(Charsets.UTF_8).contains("Toque"))
        val secret = f.hub.pairing.open(webOnly = true).secret
        assertNull(f.hub.pairing.pairWithSecret(secret).token)
        assertEquals(403, request("/web/pair", secret, origin = "http://external").status)
        val token = f.json(request("/web/pair", secret))["token"] as String
        assertEquals(403, request("/web/pair", secret).status)
        val phone = f.hub.pairing.authenticate(token)!!
        assertTrue(phone.readOnly)
        assertEquals(200, request("/web/state", token = token).status)
        assertEquals(403, request("/web/stop", token = token).status)
        f.hub.setPhoneReadOnly(phone.id, false)
        assertEquals(409, request("/web/stop", "stale", token).status)
        assertEquals(403, request("/api/machine/start", token = token).status)
        f.hub.updateMachine(Snaps.running())
        fun ticket() = f.json(request("/web/state", token = token))["ticket"] as String
        val pause = ticket()
        assertEquals(200, request("/web/pause", pause, token).status)
        assertEquals(409, request("/web/pause", pause, token).status)
        val old = ticket()
        f.hub.updateMachine(Snaps.paused("USER"))
        assertEquals(409, request("/web/stop", old, token).status)
        assertEquals(200, request("/web/stop", ticket(), token).status)
        assertEquals(listOf("pause", "stop"), f.host.calls)
        f.clock.advance(86400000L)
        assertEquals(401, request("/web/state", token = token).status)
    }
}

/** Bibliothèque web : ce qu'un navigateur lit, écrit, et ne peut jamais faire. */
class WebRecipesTest {
    private class Host : CompanionHostBase() {
        val stored = LinkedHashMap<String, String>()
        val trash = LinkedHashMap<String, String>()
        var page: PageRead = PageRead(error = EditError(422, "unreadable", "illisible"))
        fun put(r: Recipe) { stored[r.id] = RecipeCodec.encode(r) }
        fun get(id: String) = stored[id]?.let { RecipeCodec.decode(it) }
        override fun recipe(id: String) = get(id)
        override fun storedRecipe(id: String) = get(id)
        override val writesRecipes get() = true
        override val writesMachineSteps get() = true
        override fun writeRecipe(id: String, decide: (Recipe?, Boolean) -> RecipeWrite) =
            decide(get(id), false).also { w -> w.saved?.let { put(it) } }
        override fun readPage(url: String) = page
        var found: SiteSearch? = null
        override fun searchSites(query: String, page: Int) = found
        var ai: (Recipe) -> AdaptRead = { AdaptRead(error = EditError(422, "ai", "IA injoignable")) }
        override fun adaptRecipe(draft: Recipe, cancelled: () -> Boolean) = ai(draft)
        override fun trashRecipe(id: String, decide: (Recipe?, Boolean) -> EditError?): EditError? =
            decide(get(id), false) ?: run { trash[id] = stored.remove(id)!!; null }
        override fun trashed() = trash.values.mapNotNull { RecipeCodec.decode(it) }
        override fun restoreRecipe(id: String): EditError? { stored[id] = trash.remove(id)!!; return null }
    }

    private val host = Host()
    private val clock = FakeCompanionClock()
    private val hub = CompanionHub(host, clock, MemoryStore(), Random(3))
    private val api = CompanionApi(hub)
    private val token = hub.pairing.pairWeb(hub.pairing.open(webOnly = true).code).token!!
    private val me get() = hub.pairing.authenticate(token)!!

    private fun post(path: String, body: Any? = null, query: Map<String, String> = emptyMap()) = api.handle(HttpRequest("POST", path, query,
        mapOf("origin" to "http://10.0.0.2:8088", "host" to "10.0.0.2:8088", "authorization" to "Bearer $token", "x-toque" to "1",
            "content-type" to "application/json"), if (body == null) ByteArray(0) else Json.write(body).toByteArray(), "10.0.0.3"))
    @Suppress("UNCHECKED_CAST")
    private fun json(r: HttpResponse) = Json.parse(String(r.body, Charsets.UTF_8)) as Map<String, Any?>
    private fun code(r: HttpResponse) = ApiError.fromMap(json(r)).code
    private fun body(title: String, vararg more: Pair<String, Any?>) = linkedMapOf("title" to title, "servings" to 4, "totalMinutes" to 10,
        "difficulty" to 1, "ingredients" to listOf(mapOf("title" to "", "items" to listOf("200 g farine"))),
        "steps" to listOf(mapOf("text" to "Mélanger", "grams" to 0, "machine" to SettingWire.toMap(StepMachine(seconds = 60, speed = 2))))) + more

    @Test fun readingIsOpenWritingNeedsTheRightGivenOnTheRobot() {
        host.put(Recipe(id = "r1", title = "Lidl", steps = listOf(Step("Cuire."))))
        assertEquals(200, post("/web/read/recipes").status)
        assertEquals("Lidl", json(post("/web/read/recipes/r1"))["title"])
        assertEquals("recipes_right", code(post("/web/write/recipes/r1/copy")))
        assertEquals("recipes_right", code(post("/web/write/import", mapOf("text" to "x"))))
        assertEquals(1, host.stored.size)
        assertTrue(hub.setPhoneRecipes(me.id, true))
        assertTrue("les commandes restent fermées", me.readOnly)
        assertEquals(200, post("/web/write/recipes/r1/copy").status)
        assertEquals(403, post("/web/stop").status)
        hub.setPhoneRecipes(me.id, false)
        assertEquals("recipes_right", code(post("/web/write/recipes/r1/copy")))
        // Jamais pour un téléphone du Compagnon.
        val phone = hub.pairing.pairWithCode(hub.pairing.open().code).phone!!
        assertFalse(hub.setPhoneRecipes(phone.id, true))
    }

    @Test fun noRouteStartsResumesOrAdjustsTheMachine() {
        hub.setPhoneRecipes(me.id, true)
        hub.setPhoneReadOnly(me.id, false)
        for (kind in listOf("read", "write")) for (p in listOf("machine/start", "machine/resume", "machine/adjust", "waiting", "session/stop",
            "phones/me", "phones/me/read-only", "robot/appearance", "state", "journal", "recipes/r1/steps", "recipes/r1/steps/0"))
            assertEquals("$kind/$p", 404, post("/web/$kind/$p").status)
    }

    @Test fun theCodeDiesAfterFiveWrongTries() {
        val offer = hub.pairing.open(webOnly = true)
        val wrong = if (offer.code == "000000") "000001" else "000000"
        repeat(5) { assertNull(hub.pairing.pairWeb(wrong).token) }
        assertNull(hub.pairing.pairWeb(offer.code).token)
    }

    @Test fun searchingTheSitesNeedsTheRightAndCopiesNothing() {
        host.found = SiteSearch(listOf(RecipeSites.Hit("Yummix", "Riz", "https://yummix.fr/riz-thermomix/")), listOf("Marmiton : HTTP 500"), true)
        assertEquals("recipes_right", code(post("/web/write/import/search", mapOf("query" to "riz"))))
        hub.setPhoneRecipes(me.id, true)
        for (bad in listOf(mapOf("query" to "r"), mapOf("query" to "r".repeat(81)), mapOf("query" to "riz", "page" to 0)))
            assertEquals(400, post("/web/write/import/search", bad).status)
        val s = json(post("/web/write/import/search", mapOf("query" to "riz", "page" to 2)))
        assertEquals(listOf(1, 1, true), listOf((s["hits"] as List<*>).size, (s["errors"] as List<*>).size, s["more"]))
        assertTrue(host.stored.isEmpty())
    }

    @Test fun anAdaptationIsAskedThenReadThenSavedAndStaysAi() {
        hub.setPhoneRecipes(me.id, true)
        val d = json(post("/web/write/import", mapOf("text" to "Riz\nIngrédients\n200 g riz\nÉtapes\nCuire le riz à feu doux\nServir")))
        assertEquals(listOf(0L), d["unclear"])
        // Échec : le brouillon reste enregistrable, rien n'a été écrit.
        assertEquals("ai", code(post("/web/write/import/adapt", mapOf("draft" to d["draft"]))))
        host.ai = { r -> AdaptRead(app.toque.core.ai.AiAdapt.parse("""{"steps":[{"from":1,"text":"Cuire le riz.","machine":{"seconds":900,"speed":1,"tempC":90,"reverse":true,"accessory":"blade"},"weigh":null,"reason":"Feu doux."}]}""", r)) }
        val made = json(post("/web/write/import/adapt", mapOf("draft" to d["draft"])))
        assertTrue(host.stored.isEmpty())
        assertEquals(1, (made["changes"] as List<*>).size)
        // Le navigateur ne peut ni glisser sa recette, ni dire « pas une IA ».
        val saved = post("/web/write/import/save", mapOf("draft" to made["draft"], "mode" to "new", "aiGenerated" to false, "recipe" to mapOf("title" to "X")))
        assertEquals(200, saved.status)
        val r = host.get(json(saved)["id"] as String)!!
        assertTrue(r.aiAssisted && r.steps[0].reviewAlone)
        // Le brouillon sans IA vaut toujours, et l'adaptation demande le même droit.
        assertEquals(200, post("/web/write/import/save", mapOf("draft" to d["draft"], "mode" to "copy")).status)
        assertEquals(2, host.stored.size)
        hub.setPhoneRecipes(me.id, false)
        assertEquals("recipes_right", code(post("/web/write/import/adapt", mapOf("draft" to d["draft"]))))
    }

    @Test fun aStaleTabKeepsBothVersions() {
        hub.setPhoneRecipes(me.id, true)
        val made = json(post("/web/write/recipes", body("Pain", "draft" to "a".repeat(32))))
        val id = made["id"] as String
        // Réponse perdue, même brouillon : pas de doublon.
        post("/web/write/recipes", body("Pain", "draft" to "a".repeat(32)))
        assertEquals(1, host.stored.size)
        assertEquals(200, post("/web/write/recipes/$id/edit", body("Pain du téléphone", "version" to json(post("/web/read/recipes/$id/edit"))["version"])).status)
        assertEquals("stale", code(post("/web/write/recipes/$id/edit", body("Pain du vieil onglet", "version" to made["version"]))))
        assertEquals(200, post("/web/write/recipes/$id/fork", body("Pain du vieil onglet", "draft" to "b".repeat(32))).status)
        assertEquals(setOf("Pain du téléphone", "Pain du vieil onglet"), host.stored.values.map { RecipeCodec.decode(it)!!.title }.toSet())
        assertTrue(host.stored.values.all { RecipeCodec.decode(it)!!.steps[0].run { needsReview && reviewAlone } })
    }

    @Test fun aVariantOfAnAiRecipeStaysAnAiRecipe() {
        hub.setPhoneRecipes(me.id, true)
        host.put(Recipe(id = "perso-ai_1", title = "IA", servings = 4, aiGenerated = true, steps = listOf(Step("Servir."))))
        val r = json(post("/web/write/recipes/perso-ai_1/fork", body("Variante", "draft" to "c".repeat(32))))
        assertTrue(host.get(r["id"] as String)!!.aiAssisted)
    }

    @Test fun anImportIsPreviewedThenKeptCopiedOrReplaced() {
        hub.setPhoneRecipes(me.id, true)
        host.page = PageRead(RecipeSites.Imported("Risotto", 4, 30, listOf("200 g riz"), listOf("5 min/100°C/vitesse 1", "Servir"), null, "https://www.cookomix.com/recettes/risotto/"))
        fun preview() = json(post("/web/write/import", mapOf("text" to "https://www.cookomix.com/recettes/risotto/")))
        val first = preview()
        assertTrue("un aperçu n'enregistre rien", host.stored.isEmpty())
        fun save(d: Any?, mode: String) = post("/web/write/import/save", mapOf("draft" to d, "mode" to mode))
        val id = json(save(first["draft"], "new"))["id"] as String
        assertEquals(id, json(save(first["draft"], "new"))["id"])
        assertTrue(host.get(id)!!.steps[0].needsReview)
        val second = preview()
        assertEquals("Risotto", (second["existing"] as Map<*, *>)["title"])
        assertEquals("exists", code(save(second["draft"], "new")))
        assertNotEquals(id, json(save(second["draft"], "copy"))["id"])
        // Changée depuis l'aperçu : pas remplacée à l'aveugle.
        val third = preview()
        host.put(host.get(id)!!.copy(title = "Retouchée"))
        assertEquals("stale", code(save(third["draft"], "replace")))
        assertEquals(200, save(preview()["draft"], "replace").status)
        assertEquals("Risotto", host.get(id)!!.title)
        assertEquals("draft_expired", code(save("autre", "new")))
        assertEquals(400, post("/web/write/import", mapOf("text" to "")).status)
    }

    @Test fun theTrashIsReversibleAndNeedsTheCurrentVersion() {
        hub.setPhoneRecipes(me.id, true)
        host.put(Recipe(id = "r1", title = "Lidl", steps = listOf(Step("Cuire."))))
        host.put(Recipe(id = "perso-a", title = "À moi", servings = 4, steps = listOf(Step("Servir."))))
        assertEquals("not_user", code(post("/web/write/recipes/r1/trash", mapOf("version" to ""))))
        assertEquals("stale", code(post("/web/write/recipes/perso-a/trash", mapOf("version" to "ancienne"))))
        assertEquals(200, post("/web/write/recipes/perso-a/trash", mapOf("version" to RecipeEdits.version(host.get("perso-a")!!))).status)
        assertNull(host.get("perso-a"))
        assertEquals("perso-a", ((json(post("/web/read/trash"))["items"] as List<*>)[0] as Map<*, *>)["id"])
        assertEquals(200, post("/web/write/trash/perso-a/restore").status)
        assertEquals("À moi", host.get("perso-a")!!.title)
    }
}

/** Commandes machine sans effet, catalogue vide : le reste est à l'essai. */
abstract class CompanionHostBase : CompanionHost {
    override fun pause() = CommandResult.OK
    override fun resume(stillAllowed: () -> Boolean) = CommandResult.OK
    override fun stop() = CommandResult.OK
    override fun adjust(prepare: () -> AdjustCommand) = CommandResult.OK
    override fun tare() = CommandResult.OK
    override fun catalog(query: CatalogQuery) = CatalogPageWire()
    override fun image(recipeId: String): ImageData? = null
}
