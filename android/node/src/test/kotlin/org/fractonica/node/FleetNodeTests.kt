package org.fractonica.node

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import org.fractonica.link.client.Board
import org.fractonica.link.client.FleetLink
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.client.NodeEnrolment
import org.fractonica.link.records.get
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetNodeTests : NodeTest(NodeBlock(deviceID = "02a0b1c2d3e4", board = "android-phone", profile = "fractonica")) {
    private fun board(link: FleetLink): Board? = link.status.fleet.boards[block.deviceID]

    private suspend fun watching(): FleetLink {
        val link = FleetLink { api }
        teardown.add { link.stop() }
        link.start()
        eventually("the link opens") { link.status.state == FleetLink.State.Open }
        return link
    }

    @Test
    fun itIsThereWithItsBatteryAndGoesToSleep() = test {
        val link = watching()
        assertTrue(node.start(with = api.enrol(block), battery = NodeBattery(percent = 71, charger = NodeBattery.Charger.Unplugged)))
        eventually("the node is linked") { node.isLinked }
        eventually("the hub shows it") { board(link)?.isHere == true }
        fun value(key: String) = board(link)?.values?.get("battery")?.get(key)
        eventually("its battery") { value("percent")?.integer == 71L }
        assertEquals("fr.battery", board(link)?.instrument("battery")?.capability)
        node.set(battery = NodeBattery(percent = 72, charger = NodeBattery.Charger.Charging))
        eventually("the battery's change") {
            value("percent")?.integer == 72L && (value("charger")?.string == "charging" || value("charger")?.integer == 2L)
        }
        node.stop(FleetNode.Goodbye.Sleep)
        assertFalse(node.isRunning)
        assertFalse(node.isLinked)
        eventually("it said why it went", within = 3.0) { board(link)?.isHere == false }
        assertEquals("sleep", board(link)?.reason)

        // It wakes: the same device, another boot.
        node.start(with = api.enrol(block))
        eventually("it is back") { board(link)?.isHere == true }
    }

    @Test
    fun identifyComesOnTheMainThread() = test {
        val link = watching()
        val asked = ArrayList<String>()
        node.onIdentify = { asked += Thread.currentThread().name.substringBefore(' ') }
        node.start(with = api.enrol(block))
        eventually("the hub shows it") { board(link)?.isHere == true }
        val answer = link.send("identify", to = "node", of = "test-phone")
        assertTrue("$answer", answer.ok)
        eventually("the app is asked") { asked.isNotEmpty() }
        assertEquals(listOf("main"), asked)
        assertNull("a device without a battery shows none", board(link)?.instrument("battery"))
    }

    @Test
    fun startsAndStopsInTurn() = test {
        val enrolment = api.enrol(block)
        repeat(3) {
            assertTrue(node.start(with = enrolment))
            assertTrue("the second start finds it running", node.start(with = enrolment))
            node.stop(FleetNode.Goodbye.Sleep)
        }
        // Stopped before it had started: nothing is left running, and another start works.
        val starting = async(start = CoroutineStart.UNDISPATCHED) { node.start(with = enrolment) }
        node.stop(FleetNode.Goodbye.Sleep)
        assertFalse(starting.await())
        assertFalse(node.isRunning)
        assertTrue(node.start(with = enrolment))
        eventually("it is linked") { node.isLinked }
    }

    /** Whoever asked is gone before it is done: it is done all the same. */
    @Test
    fun aStartAndAStopAreNotCalledOff() = test {
        val enrolment = api.enrol(block)
        val starting = async(start = CoroutineStart.UNDISPATCHED) { node.start(with = enrolment) }
        starting.cancel()
        eventually("it is linked") { node.isLinked }
        val stopping = async(start = CoroutineStart.UNDISPATCHED) { node.stop(FleetNode.Goodbye.Sleep) }
        stopping.cancel()
        assertTrue("the next one waits its turn", node.start(with = enrolment))
        eventually("it is linked again") { node.isLinked }
        node.stopAndWait(FleetNode.Goodbye.Shutdown)
        assertFalse(node.isRunning || node.isLinked)
    }

    @Test
    fun unpairedItLosesItsPlace() = test {
        node.start(with = api.enrol(block))
        eventually("it is linked") { node.isLinked }
        api.revokeSelf(timeout = 5.0)
        eventually("the hub ends the session") { !node.isLinked }
    }

    @Test
    fun numbersNoNodeCanHaveAreRefused() = test {
        val bad = NodeEnrolment(
            deviceID = "nonsense", alias = "x", aliasRevision = 0, address = 9, network = 42, epochFloor = 1,
            host = "127.0.0.1", ip = "127.0.0.1", port = 1,
        )
        assertFalse(node.start(with = bad))
        assertFalse(node.isRunning)
        delay(100)
        assertFalse(node.isLinked)
    }

    @Test
    fun aBatteryIsAShare() {
        assertEquals(100, NodeBattery(percent = 140, charger = NodeBattery.Charger.Unknown).percent)
        assertEquals(0, NodeBattery(percent = -3, charger = NodeBattery.Charger.Unknown).percent)
    }
}
