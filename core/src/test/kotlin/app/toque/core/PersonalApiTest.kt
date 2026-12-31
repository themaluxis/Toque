package app.toque.core

import app.toque.core.ai.AiProtocol
import app.toque.core.ai.PersonalApi
import org.junit.Assert.*
import org.junit.Test

class PersonalApiTest {
    @Test fun endpoint() {
        assertEquals("https://pi.local:8443/path/v1", PersonalApi.base("https://pi.local:8443/path/v1/v1/", false))
        assertEquals("http://192.168.0.4/v1", PersonalApi.base("http://192.168.0.4", true))
        for (bad in listOf("http://example.org", "https://example.org?token=x", "https://x@y", "http://192.168.0.4.example.org"))
            assertThrows(Exception::class.java) { PersonalApi.base(bad, true) }
        assertThrows(Exception::class.java) { PersonalApi.base("http://pi.local", false) }
    }
    @Test fun aliases() {
        assertEquals(listOf("agent"), PersonalApi.models("""{"data":[{"id":"agent"},{"id":"agent"}]}"""))
    }
    @Test fun objectAmongText() {
        assertEquals("""{"a":{"b":1}}""", AiProtocol.jsonObject("Voici :\n```json\n{\"a\":{\"b\":1}}\n```\nBon appétit"))
        assertThrows(Exception::class.java) { AiProtocol.jsonObject("Je ne peux pas.") }
    }
}
