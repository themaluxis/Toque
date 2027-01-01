package app.toque.recipes

import android.content.Context
import android.graphics.BitmapFactory
import app.toque.ExtraRoots
import app.toque.core.i18n.tr
import app.toque.core.recipes.Cookomix
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException

/**
 * Lecture d'une page de recette ou de sa photo, pour l'écran du robot et le navigateur. Seules les adresses
 * que [Cookomix] accepte sont ouvertes, sans suivre de redirection et sans aucun identifiant.
 */
object PageFetch {
    private class SiteStatus(val code: Int) : Exception()
    private class MissingRecipe : Exception()

    fun recipe(c: Context, url: String): Cookomix.Imported {
        val page = requireNotNull(Cookomix.normalize(url))
        return Cookomix.parse(get(c, page, photo = false).toString(Charsets.UTF_8), page) ?: throw MissingRecipe()
    }

    fun photo(c: Context, url: String): ByteArray {
        val bytes = get(c, requireNotNull(Cookomix.photoUrl(url)), photo = true)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outHeight in 64..4096 && bounds.outWidth in 64..4096 && bounds.outHeight <= bounds.outWidth * 3)
        return bytes
    }

    fun message(error: Throwable): String = when (error) {
        is SiteStatus -> tr("Cookomix a répondu HTTP %d. Vérifiez le lien final ou collez le texte.", error.code)
        is MissingRecipe -> tr("Page reçue sans recette lisible. Collez le texte.")
        is SSLException -> tr("Connexion sécurisée impossible. Vérifiez la date du robot et le certificat.")
        is IOException -> tr("Cookomix est inaccessible. Vérifiez le Wi-Fi ou collez le texte.")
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
            return conn.inputStream.use { stream ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= limit)
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } finally { conn.disconnect() }
    }
}
