package app.toque.ui.screens

import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import app.toque.ai.AiClient
import app.toque.core.i18n.tr
import app.toque.core.recipes.*
import app.toque.recipes.PageFetch
import app.toque.ui.MainActivity
import app.toque.ui.Screen
import app.toque.ui.Ui

internal class ImportScreen(a: MainActivity) : Screen(a) {
    override val title = tr("Importer")
    private var generation = 0
    private val preview = Ui.vertical(c)
    private val info = Ui.text(c, "", 18f, Ui.TEXT2)

    override fun build(): View {
        val form = Ui.vertical(c)
        val input = Edit.field(c, "", tr("Lien Cookomix ou texte avec titre, ingrédients et étapes"), lines = 4)
        form.addView(input)
        form.addView(Ui.button(c, tr("Aperçu"), Ui.Style.PRIMARY) {
            a.hideKeyboard()
            val text = input.text.toString().trim()
            val job = ++generation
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
        }, Ui.lp(t = 8))
        form.addView(info)
        form.addView(preview)
        return Ui.scroll(c, form)
    }

    override fun onHide() { generation++ }

    private fun showDraft(r: Recipe, image: String?) {
        info.text = listOf(r.title, r.notes, r.allIngredients.joinToString(" · ") { it.display }).joinToString("\n")
        val photo = CheckBox(c).apply { text = tr("Télécharger la photo après enregistrement"); setTextColor(Ui.TEXT) }
        if (image != null && Cookomix.photoUrl(image) != null) preview.addView(photo)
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
