package app.toque.recipes

import android.content.Context
import android.graphics.BitmapFactory
import app.toque.ExtraRoots
import app.toque.core.i18n.tr
import app.toque.core.companion.SiteSearch
import app.toque.core.recipes.RecipeSites
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

/**
 * Lecture d'une page de recette ou de sa photo, pour l'écran du robot et le navigateur. Seules les adresses
 * que [RecipeSites] accepte sont ouvertes, sans suivre de redirection et sans aucun identifiant.
 */
object PageFetch {
    private class SiteStatus(val code: Int) : Exception()
    private class MissingRecipe : Exception()

    fun recipe(c: Context, url: String): RecipeSites.Imported {
        val page = requireNotNull(RecipeSites.normalize(url))
        return RecipeSites.parse(get(c, page, photo = false).toString(Charsets.UTF_8), page) ?: throw MissingRecipe()
    }

    /** La page [page] de la recherche de [query], tous les sites à la fois. Un site en panne n'empêche pas les autres. */
    fun search(c: Context, query: String, page: Int): SiteSearch {
        val asked = RecipeSites.all.mapNotNull { s -> RecipeSites.searchUrl(s, query, page)?.let { s to it } }
        val got = java.util.concurrent.ConcurrentHashMap<String, Result<List<RecipeSites.Hit>>>()
        asked.map { (site, url) ->
            Thread {
                got[site.name] = runCatching {
                    try { RecipeSites.hits(site, get(c, url, photo = false).toString(Charsets.UTF_8)) }
                    catch (e: SiteStatus) { if (e.code == 404) emptyList() else throw e } // « aucun résultat » chez Marmiton
                }
            }.apply { start() }
        }.forEach { it.join() }
        val results = asked.map { it.first.name to got.getValue(it.first.name) }
        return SiteSearch(results.flatMap { it.second.getOrDefault(emptyList()) },
            results.mapNotNull { (name, r) -> r.exceptionOrNull()?.let { "$name : " + message(it) } },
            asked.any { (s, _) -> RecipeSites.searchUrl(s, query, page + 1) != null && got[s.name]?.getOrNull()?.isNotEmpty() == true })
    }

    fun photo(c: Context, url: String): ByteArray {
        val bytes = get(c, requireNotNull(RecipeSites.photoUrl(url)), photo = true)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outHeight in 64..4096 && bounds.outWidth in 64..4096 && bounds.outHeight <= bounds.outWidth * 3)
        return bytes
    }

    fun message(error: Throwable): String = when (error) {
        is SiteStatus -> tr("Le site a répondu HTTP %d. Vérifiez le lien final ou collez le texte.", error.code)
        is MissingRecipe -> tr("Page reçue sans recette lisible. Collez le texte.")
        is SSLException -> tr("Connexion sécurisée impossible. Vérifiez la date du robot et le certificat.")
        is IOException -> tr("Le site est inaccessible. Vérifiez le Wi-Fi ou collez le texte.")
        else -> tr("Import impossible. Vérifiez le lien ou collez le texte.")
    }

    private fun get(c: Context, address: String, photo: Boolean): ByteArray {
        val conn = URL(address).openConnection() as HttpsURLConnection
        try {
            conn.sslSocketFactory = ExtraRoots.socketFactory(c)
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", if (photo) "image/*" else "text/html")
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            val code = conn.responseCode
            if (code != 200) throw SiteStatus(code)
            val limit = if (photo) 4_000_000 else 3 * 1024 * 1024
            val end = System.nanoTime() + 30_000_000_000L
            return conn.inputStream.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= limit)
                    if (System.nanoTime() > end) throw IOException("slow")
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } finally { conn.disconnect() }
    }
}
