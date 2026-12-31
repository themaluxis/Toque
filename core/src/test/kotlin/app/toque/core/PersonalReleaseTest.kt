package app.toque.core

import app.toque.core.update.Releases
import org.junit.Assert.*
import org.junit.Test

class PersonalReleaseTest {
    @Test fun upgradeFromFirstPersonalBuild() {
        assertTrue(Releases.isNewer("0.17.0.2", "0.17.0"))
        assertFalse(Releases.isNewer("0.17.0.2", "0.17.0.2"))
        assertFalse(Releases.isNewer("0.17.0.2", "0.17.0.3"))
        assertTrue(Releases.isNewer("0.17.0.10", "0.17.0.9"))
        assertTrue(Releases.isNewer("0.18.0.1", "0.17.0.10"))
    }

    @Test fun onlyPersonalConnect() {
        val name = "Toque-personal-Connect-0.17.0.2.apk"
        val json = """{"tag_name":"v0.17.0.2","assets":[{"name":"$name","browser_download_url":"https://github.com/themaluxis/Toque/releases/download/v0.17.0.2/$name"}]}"""
        assertEquals(name, Releases.personal(json, false).apkName)
        assertThrows(IllegalArgumentException::class.java) { Releases.personal(json, true) }
        assertThrows(IllegalArgumentException::class.java) { Releases.personal(json.replace("themaluxis/Toque", Releases.REPO), false) }
        assertThrows(IllegalArgumentException::class.java) { Releases.personal(json.replace("personal-Connect", "smart"), false) }
    }
}
