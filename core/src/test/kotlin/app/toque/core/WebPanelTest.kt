package app.toque.core

import app.toque.core.companion.*
import org.junit.Assert.*
import org.junit.Test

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
