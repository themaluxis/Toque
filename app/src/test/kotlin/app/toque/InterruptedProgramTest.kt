package app.toque

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Looper
import app.toque.core.machine.FaultCode
import app.toque.core.machine.JobState
import app.toque.core.machine.MachineLoop
import app.toque.core.machine.Programs
import app.toque.core.machine.Verdict
import app.toque.core.protocol.Direction
import app.toque.machine.MachineClient
import app.toque.machine.MachineService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** Le service machine disparaît pendant un programme : état inconnu, puis « cuisson interrompue », sans reprise. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ScreenshotApp::class)
class InterruptedProgramTest {
    private val app get() = RuntimeEnvironment.getApplication() as ScreenshotApp
    private val client get() = app.machine
    private val name get() = ComponentName(app, MachineService::class.java)
    private val services = ArrayList<ServiceController<MachineService>>()

    @After fun tearDown() {
        for (s in services) try { s.destroy() } catch (_: Throwable) {}
        idle()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitFor(what: String, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!cond()) {
            assertTrue("attente trop longue : $what", System.currentTimeMillis() < end)
            idle()
        }
    }

    private val connection get() = MachineClient::class.java.getDeclaredField("connection")
        .apply { isAccessible = true }.get(client) as ServiceConnection

    private fun newService(): MachineService =
        Robolectric.buildService(MachineService::class.java).create().also { services += it }.get()

    private fun binder(s: MachineService) = s.onBind(Intent(app, MachineService::class.java))

    /** Une première session, un programme en cours. */
    private fun cooking(): MachineService {
        val s = newService()
        shadowOf(app).setComponentNameAndServiceForBindService(name, binder(s))
        client.connect()
        waitFor("base prête") { client.snapshot.ready }
        client.start(Programs.manual(2, 0, Direction.CLOCKWISE, 60_000, label = "Soupe")) { assertTrue(it.ok) }
        waitFor("programme en cours") { client.snapshot.state == JobState.RUNNING }
        return s
    }

    /** Le processus meurt : sa boucle s'arrête net, sans passer par la fin du service. */
    private fun kill(s: MachineService) {
        val f = MachineService::class.java.getDeclaredField("loop").apply { isAccessible = true }
        (f.get(s) as MachineLoop).shutdown()
        idle()
        connection.onServiceDisconnected(name)
    }

    @Test fun aDeadServiceIsReportedAsInterruptedUntilAcknowledged() {
        val first = cooking()
        var reply: Verdict? = null
        client.pause { reply = it }
        kill(first)
        assertTrue(client.snapshot.stateUnknown)
        assertEquals("pas de faux « arrêté »", JobState.RUNNING, client.snapshot.state)
        assertFalse("commande en attente refusée", reply!!.ok)

        // Deux redémarrages sans acquittement : l'alerte revient à chaque fois.
        repeat(2) {
            val next = newService()
            connection.onServiceConnected(name, binder(next))
            waitFor("alerte") { !client.snapshot.stateUnknown && client.snapshot.link.name == "READY" }
            assertEquals(FaultCode.INTERRUPTED.name, client.snapshot.faultCode)
            assertTrue(client.snapshot.faultMessage.contains("Soupe"))
            assertNull("rien ne repart tout seul", client.snapshot.state)
            if (it == 0) kill(next)
        }
        var started: Verdict? = null
        client.start(Programs.manual(2, 0, Direction.CLOCKWISE, 60_000)) { started = it }
        waitFor("refus") { started != null }
        assertTrue(started!!.has("fault"))

        client.acknowledge { assertTrue(it.message, it.ok) }
        waitFor("acquittée") { !client.snapshot.hasFault }
        idle()
        // Acquittée : le service suivant démarre sans alerte.
        kill(services.last().get())
        connection.onServiceConnected(name, binder(newService()))
        waitFor("base prête") { client.snapshot.ready }
    }

    /** Liaison coupée mais service vivant : le programme tournait toujours, et l'arrêt marche. */
    @Test fun aLostLinkToALivingServiceRestoresTheProgram() {
        val s = cooking()
        connection.onServiceDisconnected(name)
        assertTrue(client.snapshot.stateUnknown)
        connection.onServiceConnected(name, binder(s))
        waitFor("état retrouvé") { !client.snapshot.stateUnknown }
        assertFalse(client.snapshot.hasFault)
        assertEquals(JobState.RUNNING, client.snapshot.state)
        client.stop()
        waitFor("arrêté") { client.snapshot.state == JobState.ABORTED }
    }
}
