package app.toque

import app.toque.ai.AiClient
import app.toque.core.ai.AiProtocol
import app.toque.core.ai.AiProtocol.Ask
import app.toque.core.ai.PersonalApi
import app.toque.core.companion.*
import app.toque.core.json.Json
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ScreenshotApp::class)
class PersonalProxyTest {
    @Test fun canDiscoverModelsBeforeSelectingOne() {
        val settings = app.toque.ai.AiSettings(RuntimeEnvironment.getApplication())
        assertTrue(settings.configure("https://pi.local/v1", ""))
        assertSame(PersonalApi.provider, settings.textProvider)
        assertEquals("", settings.textModel)
        assertTrue(settings.configure("https://pi.local/v1", "kitchen"))
        assertEquals("kitchen", settings.searchModel)
        assertEquals("kitchen", settings.textModel)
    }

    @Test fun compatibleServer() {
        val replies = LinkedBlockingQueue<HttpResponse>()
        val seen = LinkedBlockingQueue<String>()
        val server = HttpServer(object : HttpHandler {
            override fun handle(request: HttpRequest): HttpResponse {
                if (request.header("authorization") != "Bearer sample" ||
                    (Json.parse(request.bodyText) as Map<*, *>)["model"] != "kitchen")
                    return HttpResponse.text(403, "")
                // Un agent ignore response_format : le schéma doit aussi être dans la consigne.
                val system = (((Json.parse(request.bodyText) as Map<*, *>)["messages"] as List<*>)[0] as Map<*, *>)["content"] as String
                assertTrue("additionalProperties" in system)
                seen.add(request.path)
                return replies.poll() ?: HttpResponse.text(500, "")
            }
        }, 0, InetAddress.getByName("127.0.0.1"))
        server.start()
        try {
            val task = AiClient.Task().apply { base = "http://127.0.0.1:${server.boundPort}/gateway/v1" }
            fun ask(type: Ask) = AiClient.respond(task, RuntimeEnvironment.getApplication(), PersonalApi.provider,
                "sample", "kitchen", "instructions", "request", type)
            fun answer(text: String) {
                replies.add(HttpResponse.json(200, mapOf("choices" to listOf(mapOf("finish_reason" to "stop", "message" to mapOf("content" to text))))))
            }
            answer("""{"query":"riz","ingredients":[],"exclude":[],"diet":"any","servings":0,"maxMinutes":0}""")
            assertEquals("riz", AiProtocol.parseSearch(ask(Ask.SEARCH)).query)
            answer("""Voici : {"items":[],"groups":[]} Voilà.""")
            assertTrue(AiProtocol.parseTidy(ask(Ask.TIDY), 1).groups.isEmpty())
            answer("""{"title":"Test","ingredients":[{"qty":"1","name":"riz","unit":"g"}],"servings":1,"totalMinutes":1,"language":"fr","difficulty":1,"steps":[{"text":"Peser","machine":null,"weigh":null}]}""")
            assertEquals("Test", AiProtocol.parseRecipe(ask(Ask.RECIPE)).title)
            answer("""{"steps":[{"from":1,"text":"Cuire le riz.","machine":null,"weigh":null,"reason":"Durée absente."}]}""")
            val draft = app.toque.core.recipes.ConnectImport.draft(app.toque.core.recipes.ConnectImport.paste("Riz\nIngrédients\n200 g riz\nÉtapes\nCuire le riz"))
            assertTrue(app.toque.core.ai.AiAdapt.parse(ask(Ask.ADAPT), draft).recipe.aiAssisted)
            for (status in listOf(401, 302, 500, 200)) {
                replies.add(HttpResponse(status, "text/plain", "invalid".toByteArray(), mapOf("Location" to "/wrong")))
                assertThrows(Exception::class.java) { ask(Ask.SEARCH) }
            }
            task.cancel()
            assertThrows(Exception::class.java) { ask(Ask.SEARCH) }
            assertEquals(List(8) { "/gateway/v1/chat/completions" }, seen.toList())
        } finally { server.stop() }
    }
}
