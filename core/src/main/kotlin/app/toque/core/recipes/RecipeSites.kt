// Adapté de rhaiza93/bae-cuisine, voir docs/cook0-LICENSE.txt ; lecture des sections et des variantes
// « (TM31 : …) » d'après WebRecipe.kt de Tidusneo/camybrith-cooking, voir docs/camy-LICENSE.txt
package app.toque.core.recipes

import app.toque.core.json.Json

/**
 * Import d'une recette publique des sites de [all], chacun vérifié sur de vraies pages. Une page d'un autre
 * site se colle en texte. Les pages décrivent la recette en schema.org (`application/ld+json`) : titre, portions, temps,
 * ingrédients (« Chocolat noir - 200 grammes ») et étapes. Les réglages Thermomix écrits dans les étapes
 * (« 15 sec/vitesse 10 », « 5 min/100°C/vitesse 1 ») sont reconnus ensuite par l'appli, puis passent par les
 * limites de sécurité du robot comme toute recette créée.
 */
object RecipeSites {
    data class Imported(
        val title: String,
        val servings: Int,
        val totalMinutes: Int,
        /** « 200 g Chocolat noir » : quantité et unité en tête, comme une recette collée. */
        val ingredients: List<String>,
        val steps: List<String>,
        val image: String?,
        val source: String,
    )

    /**
     * Un site lu par le robot, en HTTPS et sur ce seul [host]. [page] et [photo] : les chemins acceptés, le reste
     * est refusé. [search] : l'adresse de recherche, null si le robots.txt du site la réserve aux personnes.
     */
    class Site(val name: String, val host: String, page: String, photo: String,
               val search: ((query: String, page: Int) -> String?)? = null,
               /** Recettes pour Thermomix en paragraphes : une phrase par étape, pour lire ses réglages. */
               internal val sentences: Boolean = false,
               /** Le nom d'une étape est un intertitre (« Pour le biscuit »), pas une redite de son texte. */
               internal val titled: Boolean = false) {
        internal val base = "https://$host"
        internal val page = Regex("^" + Regex.escape(base) + page + "$")
        internal val photo = Regex("^https://$photo$")
    }

    val all = listOf(
        Site("Cookomix", "www.cookomix.com", "/recettes/(?!categories/)[a-z0-9][a-z0-9-]{0,150}/",
            """(?:www\.)?cookomix\.com/wp-content/uploads/[\p{L}\p{M}0-9_./%-]+""",
            { q, p -> if (p == 1) "/recherche/?q=$q" else "/recherche/$q/page/$p/" }),
        Site("Yummix", "yummix.fr", "/(?!recettes-thermomix/)[a-z0-9-]{0,150}thermomix[a-z0-9-]{0,40}/",
            """yummix\.fr/wp-content/uploads/[\p{L}\p{M}0-9_./%-]+""",
            { q, p -> if (p == 1) "/?s=$q" else "/page/$p/?s=$q" }, sentences = true),
        // Son robots.txt ferme les pages suivantes de la recherche : la première seulement.
        Site("Marmiton", "www.marmiton.org", """/recettes/recette_[a-z0-9-]{1,150}_\d{1,9}\.aspx""",
            """assets\.afcdn\.com/recipe/[a-zA-Z0-9_./-]+""",
            { q, p -> if (p == 1 && "page" !in q && "start" !in q) "/recettes/recherche.aspx?aqt=$q" else null }),
        Site("750g", "www.750g.com", """/[a-z0-9-]{1,150}-r\d{1,9}\.htm""",
            """static\.750g\.com/images/[a-zA-Z0-9_./-]+""", titled = true),
        Site("CuisineAZ", "www.cuisineaz.com", """/recettes/(?!recettes?-\d)(?!\S*--)[a-z0-9-]{1,150}-\d{1,9}\.aspx""",
            """img\.cuisineaz\.com/[a-zA-Z0-9_./-]+""", titled = true),
    )

    private fun site(url: String): Site? = all.firstOrNull { it.page.matches(url) }
    fun siteName(url: String): String? = site(url)?.name

    /** Seules les pages de recette des sites de [all] sont acceptées : le robot ne va chercher rien d'autre. */
    fun normalize(url: String): String? {
        val u = url.trim().substringBefore('#').substringBefore('?')
            .replace("://cookomix.com/", "://www.cookomix.com/").replace("://www.yummix.fr/", "://yummix.fr/")
        return listOf(u, "$u/").firstOrNull { site(it) != null }
    }

    class Hit(val site: String, val title: String, val url: String)
    private val LINK = Regex("""<a\b[^>]*\bhref="([^"]{1,300})"[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val HEADING = Regex("""<h[23]\b[^>]*>(.*?)</h[23]>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    /** Adresse de la page [page] de la recherche de [query] sur [site], ou null s'il n'y en a pas. */
    fun searchUrl(site: Site, query: String, page: Int): String? =
        site.search?.invoke(java.net.URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20"), page)?.let { site.base + it }

    /** Les recettes d'une page de résultats : ses liens vers des pages que [normalize] accepte, rien d'autre. */
    fun hits(site: Site, html: String): List<Hit> = LINK.findAll(html).mapNotNull { m ->
        val href = m.groupValues[1].let { if (it.startsWith("/")) site.base + it else it }
        val url = normalize(href)?.takeIf { site.page.matches(it) } ?: return@mapNotNull null
        val title = clean(HEADING.find(m.groupValues[2])?.groupValues?.get(1) ?: m.groupValues[2])
        if (title.isEmpty() || title.length > 160) null else Hit(site.name, title, url)
    }.distinctBy { it.url }.take(60).toList()

    /** Adresse d'une photo d'un des sites, lettres accentuées codées (« effiloché » → « effiloch%C3%A9 ») ; null : ailleurs. */
    fun photoUrl(url: String): String? {
        if (all.none { it.photo.matches(url) }) return null
        return url.toByteArray(Charsets.UTF_8).joinToString("") { b ->
            if (b >= 0) b.toInt().toChar().toString() else "%%%02X".format(java.util.Locale.ROOT, b.toInt() and 0xFF)
        }
    }

    fun parse(html: String, source: String): Imported? {
        val site = requireNotNull(site(source))
        val recipe = blocks(html).firstNotNullOfOrNull { findRecipe(it) } ?: return null
        val title = text(recipe["name"]).ifBlank { return null }
        val ingredients = (recipe["recipeIngredient"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.let { s -> if (site.name == "Cookomix") ingredient(s) else clean(s) } }.filter { it.isNotBlank() }
        val steps = instructions(recipe["recipeInstructions"], site.titled).map { clean(it).replace(OTHER_MODEL, "") }
            .flatMap { if (site.sentences) it.split(SENTENCE) else listOf(it) }.filter { it.isNotBlank() }
        if (steps.isEmpty()) return null
        val shortTitle = title.replace(Regex("""\s+(au|avec le|avec)\s+thermomix\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*thermomix\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*:\s*la meilleure recette$""", RegexOption.IGNORE_CASE), "").trim()
        val yieldText = text(recipe["recipeYield"].let { if (it is List<*>) it.firstOrNull() else it })
        return Imported(
            title = shortTitle.ifBlank { title },
            servings = Regex("""\d+""").find(yieldText)?.value?.toIntOrNull()?.coerceIn(1, 20) ?: 4,
            totalMinutes = minutes(text(recipe["totalTime"])).takeIf { it > 0 } ?: (minutes(text(recipe["prepTime"])) + minutes(text(recipe["cookTime"]))),
            ingredients = ingredients,
            steps = steps,
            image = image(recipe["image"])?.takeIf { site.photo.matches(it) },
            source = source,
        )
    }

    private fun blocks(html: String): Sequence<Any?> =
        Regex("""<script[^>]*application/ld\+json[^>]*>(.*?)</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .findAll(html).mapNotNull { m -> try { Json.parse(m.groupValues[1].trim()) } catch (_: Exception) { null } }

    @Suppress("UNCHECKED_CAST")
    private fun findRecipe(node: Any?): Map<String, Any?>? = when (node) {
        is Map<*, *> -> {
            val m = node as Map<String, Any?>
            val type = m["@type"]
            if (type == "Recipe" || (type is List<*> && "Recipe" in type)) m else findRecipe(m["@graph"])
        }
        is List<*> -> node.firstNotNullOfOrNull { findRecipe(it) }
        else -> null
    }

    /** « 120°C (TM31 : Varoma) » : le réglage d'un autre modèle, qui ferait croire à un second réglage. */
    private val OTHER_MODEL = Regex("""\s*\(\s*TM\s?\d+[^)]*\)""", RegexOption.IGNORE_CASE)
    private val SENTENCE = Regex("""(?<=[.!?])\s+(?=\p{Lu})""")

    private fun instructions(v: Any?, titled: Boolean): List<String> = when (v) {
        is String -> v.split(Regex("""\n+""")).map { it.trim() }
        is List<*> -> v.flatMap { s ->
            when (s) {
                is String -> listOf(s)
                is Map<*, *> -> if (s["itemListElement"] != null) listOf(text(s["name"])) + instructions(s["itemListElement"], titled)
                    else listOf(listOf(if (titled) text(s["name"]) else "", text(s["text"])).filter { it.isNotBlank() }.joinToString(" : ").ifBlank { text(s["name"]) })
                else -> emptyList()
            }
        }
        else -> emptyList()
    }

    private val UNITS = listOf(
        Regex("""^kilogrammes?$""", RegexOption.IGNORE_CASE) to "kg", Regex("""^grammes?$""", RegexOption.IGNORE_CASE) to "g",
        Regex("""^millilitres?$""", RegexOption.IGNORE_CASE) to "ml", Regex("""^centilitres?$""", RegexOption.IGNORE_CASE) to "cl",
        Regex("""^décilitres?$""", RegexOption.IGNORE_CASE) to "dl", Regex("""^litres?$""", RegexOption.IGNORE_CASE) to "l",
    )

    /** « Chocolat noir - 200 grammes » → « 200 g Chocolat noir » ; « Sel » reste « Sel ». */
    fun ingredient(raw: String): String {
        val s = clean(raw)
        val cut = s.lastIndexOf(" - ")
        if (cut < 0) return s
        val name = s.substring(0, cut).trim()
        val amount = s.substring(cut + 3).trim()
        if (amount.isEmpty()) return name
        val m = Regex("""^(\d+/\d+|\d+(?:[.,]\d+)?)\s*(.*)$""").find(amount) ?: return "$name ($amount)"
        val unit = m.groupValues[2].trim()
        val short = UNITS.firstOrNull { it.first.matches(unit) }?.second ?: unit
        return listOf(m.groupValues[1], short, name).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** « PT1H20M » → 80. */
    fun minutes(iso: String): Int {
        val m = Regex("""^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?""").find(iso.trim()) ?: return 0
        val (d, h, mi) = m.destructured
        return (d.toIntOrNull() ?: 0) * 1440 + (h.toIntOrNull() ?: 0) * 60 + (mi.toIntOrNull() ?: 0)
    }

    private fun image(v: Any?): String? = when (v) {
        is String -> v
        is List<*> -> v.firstNotNullOfOrNull { image(it) }
        is Map<*, *> -> v["url"] as? String
        else -> null
    }?.takeIf { it.startsWith("https://") }

    private fun text(v: Any?): String = clean(v as? String ?: v?.toString() ?: "")

    /** Balises, entités HTML courantes et espaces. */
    private fun clean(s: String): String = s
        .replace(Regex("""&#(?:(\d{1,7})|[xX]([0-9a-fA-F]{1,6}));""")) { m ->
            val code = m.groupValues[1].toIntOrNull() ?: m.groupValues[2].toInt(16)
            if (Character.isValidCodePoint(code) && !Character.isISOControl(code)) String(Character.toChars(code)) else " "
        }
        .replace(Regex("""<[^>]+>"""), " ")
        .replace("&nbsp;", " ").replace('\u00a0', ' ').replace('\u202f', ' ').replace("&rsquo;", "’").replace("&amp;", "&")
        .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&deg;", "°")
        .replace(Regex("""\s+"""), " ").trim()
}
