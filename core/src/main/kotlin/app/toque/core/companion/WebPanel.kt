package app.toque.core.companion

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Accès local éphémère. Le navigateur ne reçoit aucun droit de lancement. */
internal class WebPanel(private val hub: CompanionHub) {
    private data class Ticket(val nonce: String, val issued: Long, val start: Long, val state: String)
    private val tickets = ConcurrentHashMap<String, Ticket>()
    private val page by lazy { javaClass.getResourceAsStream("/toque-web.html")!!.use { it.readBytes() } }

    fun handle(r: HttpRequest): HttpResponse {
        if (r.path == "/web" && r.method == "GET") return HttpResponse(200, "text/html; charset=utf-8", page,
            mapOf("Referrer-Policy" to "no-referrer", "X-Frame-Options" to "DENY",
                "Content-Security-Policy" to "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'"))
        if (r.header("x-toque") != "1" || r.method != "POST" ||
            r.header("origin") != "http://" + r.header("host")) return HttpResponse.text(403, "Origin")
        if (r.path == "/web/pair") {
            val result = hub.pairing.pairWeb(r.bodyText)
            return HttpResponse.json(if (result.token == null) 403 else 200, mapOf("token" to result.token))
        }
        val phone = hub.pairing.authenticate(r.header("authorization")?.removePrefix("Bearer "))
            ?.takeIf { it.method == "web" } ?: return HttpResponse.text(401, "Pair")
        val state = hub.state(phone)
        val job = state.job
        val now = SystemCompanionClock.monoMs()
        if (r.path == "/web/state") {
            if (tickets.size > 64) tickets.clear()
            val ticket = Ticket(UUID.randomUUID().toString(), now, job?.startedAt ?: 0L, job?.state.orEmpty())
            tickets[phone.id] = ticket
            return HttpResponse.json(200, mapOf("machine" to state.machine.toMap(), "job" to job?.toMap(),
                "session" to state.session?.toMap(), "can" to state.can.toMap(), "readOnly" to phone.readOnly,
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
}
