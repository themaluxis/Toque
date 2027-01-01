package app.toque.core.companion

import app.toque.core.ai.AiAdapt
import app.toque.core.i18n.tr
import app.toque.core.recipes.ConnectImport
import app.toque.core.recipes.RecipeSites
import app.toque.core.recipes.Recipe
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Accès local éphémère. Le navigateur ne reçoit aucun droit de lancement. Ses recettes passent par les
 * routes du Compagnon ([CompanionApi.route]), limitées à [READ] et [WRITE] ; écrire demande le droit
 * « Gérer mes recettes » ([Phone.recipes]), donné sur le robot.
 */
internal class WebPanel(private val hub: CompanionHub, private val api: CompanionApi) {
    private data class Ticket(val nonce: String, val issued: Long, val start: Long, val state: String)
    private val tickets = ConcurrentHashMap<String, Ticket>()
    private val page by lazy { javaClass.getResourceAsStream("/toque-web.html")!!.use { it.readBytes() } }

    fun handle(r: HttpRequest): HttpResponse {
        if (r.path == "/web" && r.method == "GET") return HttpResponse(200, "text/html; charset=utf-8", page,
            mapOf("Referrer-Policy" to "no-referrer", "X-Frame-Options" to "DENY",
                "Content-Security-Policy" to "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src blob:; connect-src 'self'; frame-ancestors 'none'"))
        if (r.header("x-toque") != "1" || r.method != "POST" ||
            r.header("origin") != "http://" + r.header("host")) return HttpResponse.text(403, "Origin")
        if (r.path == "/web/pair") {
            val result = hub.pairing.pairWeb(r.bodyText)
            return HttpResponse.json(if (result.token == null) 403 else 200, mapOf("token" to result.token))
        }
        val phone = hub.pairing.authenticate(r.header("authorization")?.removePrefix("Bearer "))
            ?.takeIf { it.method == "web" } ?: return HttpResponse.text(401, "Pair")
        when (r.segments.getOrNull(1)) {
            "read" -> return read(r, phone)
            "write" -> return write(r, phone)
        }
        val state = hub.state(phone)
        val job = state.job
        val now = SystemCompanionClock.monoMs()
        if (r.path == "/web/state") {
            if (tickets.size > 64) tickets.clear()
            val ticket = Ticket(UUID.randomUUID().toString(), now, job?.startedAt ?: 0L, job?.state.orEmpty())
            tickets[phone.id] = ticket
            return HttpResponse.json(200, mapOf("machine" to state.machine.toMap(), "job" to job?.toMap(),
                "session" to state.session?.toMap(), "can" to state.can.toMap(), "readOnly" to phone.readOnly, "recipes" to phone.recipes,
                "ticket" to ticket.nonce, "timers" to hub.webTimers.map { listOf(it.first, maxOf(0L, it.second - now)) }))
        }
        if (phone.readOnly) return HttpResponse.text(403, "Read only")
        val ticket = tickets.remove(phone.id)
        if (ticket == null || ticket.nonce != r.bodyText || now - ticket.issued !in 0..5000L ||
            job == null || job.startedAt != ticket.start || job.state != ticket.state) return HttpResponse.text(409, "Expired")
        val result = when (r.path) {
            "/web/pause" -> hub.pause(phone)
            "/web/stop" -> hub.stop(phone)
            else -> return HttpResponse.text(404, "Unknown")
        }
        return HttpResponse.json(if (result.ok) 200 else 409, mapOf("ok" to result.ok))
    }

    // ------------------------------------------------------------------ recettes

    private fun read(r: HttpRequest, phone: Phone): HttpResponse {
        val seg = r.segments.drop(2)
        if (seg == listOf("trash")) return HttpResponse.json(200, mapOf("items" to hub.hostRef().trashed().map { mapOf("id" to it.id, "title" to it.title) }))
        val known = seg == listOf("recipes") || seg == listOf("editor") || (seg.size == 2 && seg[0] == "recipes") ||
            (seg.size == 3 && seg[0] == "recipes" && seg[2] in READ)
        return if (known) api.route(seg, "GET", r, phone) else HttpResponse.text(404, "Unknown")
    }

    private fun write(r: HttpRequest, phone: Phone): HttpResponse {
        if (!phone.recipes) return ApiError.response(403, "recipes_right", tr("Autorisez « Gérer mes recettes » pour ce navigateur, sur le robot"))
        val seg = r.segments.drop(2)
        return when {
            seg == listOf("recipes") || (seg.size == 3 && seg[0] == "recipes" && seg[2] in WRITE) -> api.route(seg, "POST", r, phone)
            seg.size == 3 && seg[0] == "recipes" && seg[2] == "fork" -> api.createRecipe(r, phone, seg[1])
            seg.size == 3 && seg[0] == "recipes" && seg[2] == "trash" -> json(r) { m -> done(hub.trashRecipe(seg[1], m["version"] as? String ?: "")) }
            seg.size == 3 && seg[0] == "trash" && seg[2] == "restore" -> done(hub.hostRef().restoreRecipe(seg[1]))
            seg == listOf("import") -> json(r) { m -> preview(phone, (m["text"] as? String).orEmpty().trim()) }
            seg == listOf("import", "search") -> json(r) { m -> search((m["query"] as? String).orEmpty().trim(), (m["page"] as? Long ?: 1L).toInt()) }
            seg == listOf("import", "adapt") -> json(r) { m -> adapt(phone, m["draft"]) }
            seg == listOf("import", "cancel") -> json(r) { m -> find(phone, m["draft"])?.cancelled = true; done(null) }
            seg == listOf("import", "save") -> json(r) { m -> save(phone, m) }
            else -> HttpResponse.text(404, "Unknown")
        }
    }

    private fun json(r: HttpRequest, then: (Map<String, Any?>) -> HttpResponse): HttpResponse {
        val (m, err) = api.body(r)
        return err ?: then(m!!)
    }

    private fun done(e: EditError?) = if (e == null) HttpResponse.json(200, mapOf("ok" to true)) else api.writeError(e)

    /** Un import lu, pas encore enregistré : gardé ici, le navigateur ne renvoie que son numéro. */
    private class Draft(val recipe: Recipe, val photo: String?, val version: String?, val at: Long) {
        val id = UUID.randomUUID().toString()
        /** Réponse déjà donnée : un enregistrement répété (réponse perdue) ne crée pas deux recettes. */
        @Volatile var saved: HttpResponse? = null
        @Volatile var cancelled = false
    }
    /** Par navigateur : le brouillon lu, puis, s'il l'a demandée, son adaptation. Le premier reste enregistrable. */
    private val drafts = ConcurrentHashMap<String, List<Draft>>()
    private fun find(phone: Phone, id: Any?) =
        drafts[phone.id]?.firstOrNull { it.id == id && SystemCompanionClock.monoMs() - it.at < DRAFT_MS }
    private val importing = AtomicBoolean()

    /** Lecture d'un lien ou d'un texte. Rien n'est enregistré. Une seule à la fois pour tout le robot. */
    private fun preview(phone: Phone, text: String): HttpResponse {
        if (text.isEmpty() || text.length > 64_000) return ApiError.response(400, "bad_request", tr("Import impossible. Vérifiez le lien ou collez le texte."))
        if (!importing.compareAndSet(false, true)) return ApiError.response(409, "busy", tr("Un import est déjà en cours"))
        try {
            val read = if (text.startsWith("http", ignoreCase = true)) hub.hostRef().readPage(text) else PageRead(ConnectImport.paste(text))
            val raw = read.recipe ?: return api.writeError(read.error ?: EditError.of(CommandResult.noAnswer()))
            val d = newDraft(ConnectImport.draft(raw), raw.image?.takeIf { RecipeSites.photoUrl(it) != null })
            drafts[phone.id] = listOf(d)
            return show(d)
        } catch (e: IllegalArgumentException) {
            return ApiError.response(422, "unreadable", tr("Import impossible. Vérifiez le lien ou collez le texte."))
        } finally {
            importing.set(false)
        }
    }

    private fun search(query: String, page: Int): HttpResponse {
        if (query.length !in 2..80 || page !in 1..50) return ApiError.response(400, "bad_request", tr("Cherchez avec 2 à 80 caractères"))
        if (!importing.compareAndSet(false, true)) return ApiError.response(409, "busy", tr("Un import est déjà en cours"))
        try {
            val s = hub.hostRef().searchSites(query, page) ?: return ApiError.response(409, "unsupported", tr("Le robot ne lit pas les pages de recettes"))
            return HttpResponse.json(200, mapOf("hits" to s.hits.map { mapOf("site" to it.site, "title" to it.title, "url" to it.url) }, "errors" to s.errors, "more" to s.more))
        } finally {
            importing.set(false)
        }
    }

    /** L'IA du robot, sur demande expresse. Le navigateur n'envoie que le numéro du brouillon et ne reçoit aucun secret. */
    private fun adapt(phone: Phone, id: Any?): HttpResponse {
        val d = find(phone, id) ?: return expired()
        if (!importing.compareAndSet(false, true)) return ApiError.response(409, "busy", tr("Un import est déjà en cours"))
        try {
            d.cancelled = false
            val read = hub.hostRef().adaptRecipe(d.recipe) { d.cancelled }
            val p = read.proposal ?: return api.writeError(read.error ?: EditError.of(CommandResult.noAnswer()))
            val made = newDraft(p.recipe, d.photo)
            drafts[phone.id] = listOf(d, made)
            return show(made, p.changes)
        } finally {
            importing.set(false)
        }
    }

    private fun newDraft(recipe: Recipe, photo: String?) =
        Draft(recipe, photo, hub.hostRef().storedRecipe(recipe.id)?.let { RecipeEdits.version(it) }, SystemCompanionClock.monoMs())

    private fun show(d: Draft, changes: List<AiAdapt.Change> = emptyList()): HttpResponse {
        val old = hub.hostRef().storedRecipe(d.recipe.id)
        return HttpResponse.json(200, mapOf("draft" to d.id, "recipe" to Wires.recipe(d.recipe).toMap(), "photo" to (d.photo != null),
            "existing" to old?.let { mapOf("id" to it.id, "title" to it.title) },
            "unclear" to if (d.recipe.aiAssisted) emptyList() else AiAdapt.unclear(d.recipe),
            "changes" to changes.map { c -> mapOf("from" to c.from, "original" to c.original, "steps" to c.steps.mapIndexed { i, s ->
                mapOf("text" to s.text, "grams" to s.weigh?.grams, "machine" to s.machine?.let { SettingWire.toMap(it) }, "reason" to c.reasons[i]) }) }))
    }

    private fun expired() = ApiError.response(410, "draft_expired", tr("Aperçu expiré : relancez l'import"))

    /** {"draft", "mode": "new" | "copy" | "replace", "title", "photo"}. */
    private fun save(phone: Phone, m: Map<String, Any?>): HttpResponse {
        val d = find(phone, m["draft"]) ?: return expired()
        synchronized(d) {
            d.saved?.let { return it }
            val mode = m["mode"]
            if (mode != "new" && mode != "copy" && mode != "replace") return ApiError.response(400, "bad_request", "Invalid mode")
            val title = (m["title"] as? String ?: d.recipe.title).replace(Regex("\\s+"), " ").trim().take(RecipeEdits.MAX_TITLE)
            val recipe = d.recipe.copy(title = title, id = if (mode == "copy") "perso-web-" + UUID.randomUUID() else d.recipe.id)
            val w = hub.saveImport(phone, recipe, if (mode == "replace") d.version ?: "" else null)
            val saved = w.saved ?: return api.written(w)
            // La recette est enregistrée même si sa photo échoue : le navigateur le dit.
            val photoOk = m["photo"] != true || d.photo == null ||
                hub.hostRef().readPhoto(d.photo)?.let { hub.savePhoto(saved.id, it.bytes, it.contentType) == null } == true
            return HttpResponse.json(200, mapOf("id" to saved.id, "photoFailed" to !photoOk)).also { d.saved = it }
        }
    }

    /** Un grand corps seulement avec le droit d'écrire, vérifié avant de le lire. */
    fun maxBodyBytes(method: String, segments: List<String>, headers: Map<String, String>): Int? {
        if (method != "POST" || segments.getOrNull(1) != "write") return null
        val phone = hub.pairing.authenticate(headers["authorization"]?.removePrefix("Bearer "))
        if (phone?.recipes != true) return null
        return if (segments.lastOrNull() == "image") CompanionApi.MAX_PHOTO_BODY_BYTES else RecipeEdits.MAX_BODY_BYTES
    }

    private companion object {
        val READ = setOf("image", "edit")
        val WRITE = setOf("edit", "copy", "notes", "image", "servings", "favorite")
        const val DRAFT_MS = 30 * 60_000L
    }
}
