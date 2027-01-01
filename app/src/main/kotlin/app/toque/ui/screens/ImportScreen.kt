package app.toque.ui.screens

import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import app.toque.ai.AiClient
import app.toque.core.ai.AiAdapt
import app.toque.core.ai.PersonalApi
import app.toque.core.i18n.tr
import app.toque.core.recipes.*
import app.toque.recipes.PageFetch
import app.toque.ui.MainActivity
import app.toque.ui.Screen
import app.toque.ui.Ui

internal class ImportScreen(a: MainActivity) : Screen(a) {
    override val title = tr("Importer")
    private var generation = 0
    private var adapting: AiClient.Task? = null
    private val preview = Ui.vertical(c)
    private val info = Ui.text(c, "", 18f, Ui.TEXT2)

    override fun build(): View {
        val form = Ui.vertical(c)
        val input = Edit.field(c, "", tr("Lien, mots à chercher, ou texte avec titre, ingrédients et étapes"), lines = 4)
        form.addView(input)
        form.addView(Ui.button(c, tr("Aperçu"), Ui.Style.PRIMARY) {
            a.hideKeyboard()
            read(input.text.toString().trim())
        }, Ui.lp(t = 8))
        form.addView(Ui.text(c, tr("Sites lus : %s", RecipeSites.all.joinToString(", ") { it.name }), 15f, Ui.TEXT2), Ui.lp(t = 8))
        form.addView(info)
        form.addView(preview)
        return Ui.scroll(c, form)
    }

    private fun read(text: String) {
        if (!text.startsWith("http", true) && '\n' !in text) { search(text, 1); return }
        val job = ++generation
        adapting?.cancel(); adapting = null
        preview.removeAllViews()
        info.text = "…"
        Thread {
            val result = runCatching {
                val raw = if (text.startsWith("http", true)) PageFetch.recipe(a, text) else ConnectImport.paste(text)
                ConnectImport.draft(raw) to raw.image
            }
            a.runOnUiThread {
                if (generation == job && a.current === this) {
                    result.fold({ (draft, image) -> showDraft(draft, image) }, { error ->
                        info.text = PageFetch.message(error)
                    })
                }
            }
        }.start()
    }

    /** Des liens à lire : rien n'est copié tant que la recette n'est pas enregistrée. */
    private fun search(query: String, page: Int) {
        if (query.length !in 2..80) { info.text = tr("Cherchez avec 2 à 80 caractères"); return }
        val job = ++generation
        adapting?.cancel(); adapting = null
        if (page == 1) preview.removeAllViews()
        info.text = "…"
        Thread {
            val found = PageFetch.search(a, query, page)
            a.runOnUiThread {
                if (generation != job || a.current !== this) return@runOnUiThread
                info.text = (found.errors + if (found.hits.isEmpty()) listOf(tr("Aucune recette trouvée")) else emptyList()).joinToString("\n")
                for (hit in found.hits) preview.addView(Ui.button(c, "${hit.title} · ${hit.site}", Ui.Style.SECONDARY) { read(hit.url) }, Ui.lp(t = 8))
                if (found.more) {
                    lateinit var next: View
                    next = Ui.button(c, tr("Plus de résultats"), Ui.Style.PRIMARY) { preview.removeView(next); search(query, page + 1) }
                    preview.addView(next, Ui.lp(t = 8))
                }
            }
        }.start()
    }

    override fun onHide() { generation++; adapting?.cancel(); adapting = null }

    /** L'IA reçoit seulement ces étapes, les ingrédients et les portions. Tout échec laisse le brouillon affiché. */
    private fun offerAdaptation(r: Recipe, image: String?) {
        val n = AiAdapt.unclear(r).size
        if (n == 0) return
        val line = Ui.text(c, tr("%d étape(s) sans réglage reconnu", n), 17f, Ui.WARN)
        preview.addView(line, Ui.lp(t = 12))
        preview.addView(Ui.button(c, tr("Adapter au Connect"), Ui.Style.SECONDARY) {
            val running = adapting
            val missing = AiAccess.of(a, PersonalApi.provider)
            if (running != null) { running.cancel(); adapting = null; line.text = tr("Adaptation annulée") }
            else if (missing != null) { a.toast(missing.message, Ui.WARN); missing.open() }
            else a.confirm(tr("Adapter au Connect"), tr("Seuls ces étapes, les ingrédients et les portions partent vers votre API personnelle. Rien n'est enregistré."), tr("Continuer")) {
                line.text = tr("Demande IA en cours… Touchez de nouveau le bouton pour annuler.")
                adapting = AiClient.adapt(c, r) { result ->
                    adapting = null
                    val p = result.value
                    if (p == null) line.text = result.error
                    else {
                        preview.removeAllViews()
                        showDraft(p.recipe, image, p.changes)
                        preview.addView(Ui.button(c, tr("Revenir au brouillon sans IA"), Ui.Style.SECONDARY) { preview.removeAllViews(); showDraft(r, image) })
                    }
                }
            }
        })
    }

    private fun showChanges(r: Recipe, changes: List<AiAdapt.Change>) {
        preview.addView(Ui.text(c, tr("Proposé par l'IA, à relire") + " · " + tr("Ingrédients et portions inchangés (%d)", r.servings), 18f, Ui.WARN), Ui.lp(t = 12))
        for (ch in changes) {
            preview.addView(Ui.text(c, "${ch.from + 1}. ${ch.original}", 17f, Ui.TEXT2), Ui.lp(t = 12))
            ch.steps.forEachIndexed { i, s ->
                val action = s.machine?.summary ?: s.weigh?.let { tr("Peser %d g", it.grams) } ?: tr("Action manuelle")
                preview.addView(Ui.text(c, "→ ${s.text}\n$action\n${ch.reasons[i]}", 17f, Ui.TEXT))
            }
        }
    }

    private fun showDraft(r: Recipe, image: String?, changes: List<AiAdapt.Change> = emptyList()) {
        info.text = listOf(r.title, r.notes, r.allIngredients.joinToString(" · ") { it.display }).joinToString("\n")
        val photo = CheckBox(c).apply { text = tr("Télécharger la photo après enregistrement"); setTextColor(Ui.TEXT) }
        if (image != null && RecipeSites.photoUrl(image) != null) preview.addView(photo)
        r.steps.forEach { step ->
            val row = Ui.horizontal(c)
            row.addView(Ui.text(c, step.text, 18f, Ui.TEXT), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            val action = step.machine?.let { tr("À vérifier") + " · " + it.summary }
                ?: step.weigh?.let { tr("Peser %d g", it.grams) } ?: tr("Action manuelle")
            row.addView(Ui.text(c, action, 17f, Ui.TEXT2), LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
            preview.addView(row, Ui.lp(t = 12))
        }
        fun edit(draft: Recipe, replace: Boolean = false) {
            a.replace(RecipeEditScreen(a, draft, isNew = true, replaces = replace,
                importedPhoto = image?.takeIf { photo.isChecked }))
        }
        if (r.aiAssisted) showChanges(r, changes) else offerAdaptation(r, image)
        val old = a.app.recipes.get(r.id)
        if (old == null) preview.addView(Ui.button(c, tr("Modifier"), Ui.Style.PRIMARY) { edit(r) })
        else {
            preview.addView(Ui.text(c, old.title, 20f, Ui.WARN))
            preview.addView(Ui.button(c, tr("Conserver"), Ui.Style.SECONDARY) { a.back() })
            preview.addView(Ui.button(c, tr("Créer une copie"), Ui.Style.SECONDARY) { edit(r.copy(id = "perso-web-" + java.util.UUID.randomUUID())) })
            preview.addView(Ui.button(c, tr("Remplacer"), Ui.Style.SECONDARY) { edit(r.copy(image = old.image), true) })
        }
    }

    companion object {
        fun loadPhoto(a: MainActivity, r: Recipe, url: String) {
            val repo = a.app.recipes
            Thread {
                val name = runCatching {
                    val bytes = PageFetch.photo(a, url)
                    AiClient.storeImage(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), repo.imagesDir)
                }.getOrNull() ?: return@Thread
                a.runOnUiThread {
                    val current = repo.get(r.id)
                    if (current == null || current.image != r.image) repo.removeUnusedImage(name)
                    else {
                        repo.photoSaved(name)
                        repo.saveUser(current.copy(image = name))
                        repo.removeUnusedImage(r.image)
                    }
                }
            }.start()
        }
    }
}
