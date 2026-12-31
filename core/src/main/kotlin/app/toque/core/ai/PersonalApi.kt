package app.toque.core.ai

import java.net.URI
import app.toque.core.json.Json

object PersonalApi {
    val provider = AiProvider("personal", "API personnelle", "", emptyList(), emptyList(), "", "", emptyList())

    fun base(value: String, allowHttp: Boolean): String {
        val uri = URI(value.trim())
        val host = requireNotNull(uri.host)
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
        require(uri.port == -1 || uri.port in 1..65535)
        val ip = host.split('.').mapNotNull { it.toIntOrNull() }
        val local = ip.size == 4 && ip.joinToString(".") == host && ip.all { it in 0..255 } &&
            (ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31)
        require(uri.scheme == "https" || allowHttp && uri.scheme == "http" && (local || host.endsWith(".local")))
        val path = uri.rawPath.orEmpty().trimEnd('/')
        require(path.matches(Regex("(/[a-zA-Z0-9._~-]+)*")) && path.split('/').none { it == "." || it == ".." })
        return uri.scheme + "://" + uri.rawAuthority + path.replace(Regex("(/v1)+$"), "") + "/v1"
    }

    fun models(raw: String): List<String> {
        val data = (Json.parse(raw) as Map<*, *>)["data"] as List<*>
        return data.mapNotNull { (it as? Map<*, *>)?.get("id") as? String }
            .filter { it.length in 1..160 && it.none(Char::isISOControl) }.distinct().sorted()
    }
}
