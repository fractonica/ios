package org.fractonica.node

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.link.Tick
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.StreamViewer
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertNotNull
import org.junit.Rule

/**
 * A node on a private hub: a real session over loopback, never the lab hub. One node a process, so the tests run one after the
 * other. Nothing here sees, hears or measures anything real: the pictures, the tone and the samples are made.
 */
abstract class NodeTest(protected val block: NodeBlock, private val instruments: List<NodeInstrument> = emptyList()) {
    @get:Rule
    val teardown = Teardown()

    /** In the place of the app's main thread. */
    private val main = Executors.newSingleThreadExecutor { Thread(it, "main") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val makers = HashMap<Int, Job>()

    protected lateinit var hub: TestHub
    protected lateinit var api: HubAPI
    protected val folder = temporaryFolder("fx-node")
    protected val node = FleetNode(folder, block.board, block.profile, version = "0.1.0", instruments, scope)

    /** Every wish, in the order it came: `0 720x1280`, `2 48000`, `1 streams at 100`, `0 rests`. */
    protected val wishes = ArrayList<String>()

    /** [scopes]: what the app that is the device may do on the hub. */
    protected fun test(
        scopes: List<String> = listOf("read", "write", "devices", "node"), body: suspend CoroutineScope.() -> Unit,
    ) = runBlocking(main) {
        teardown.add { main.close() }
        teardown.add { folder.deleteRecursively() }
        hub = teardown.closing(TestHub())
        teardown.add {
            withContext(main) {
                scope.cancel()
                node.stop(FleetNode.Goodbye.Shutdown)
            }
        }
        hub.op("network_set", jsonOf("ssid" to "test-net"))
        api = hub.otherClient("Test Phone", scopes).api
        body()
    }

    protected suspend fun start() {
        val info = api.info()
        assertNotNull("the hub says where streams go", info.streamPort)
        node.start(with = api.enrol(block), streamPort = info.streamPort)
        eventually("the node is linked") { node.isLinked }
    }

    protected fun watch(instrument: String, hears: Boolean = false, measures: Boolean = false, start: JSONObject = JSONObject()): StreamViewer =
        teardown.closing(StreamViewer(hub, device = "test-phone", instrument, hears, measures, start))

    protected suspend fun flows(viewer: StreamViewer, what: String = "pictures come") {
        val before = viewer.seen
        eventually(what) { viewer.seen.let { it.pictures > before.pictures + 5 || it.samples > before.samples + 9600 } }
    }

    /** Instead of whatever this instrument made before. */
    private fun makes(number: Int, body: (suspend CoroutineScope.() -> Unit)?) {
        makers.remove(number)?.cancel()
        if (body != null) makers[number] = scope.launch(Dispatchers.Default, block = body)
    }

    protected val isMaking: Boolean get() = makers.isNotEmpty()

    protected fun film(number: Int, wish: CameraWish?, stands: Boolean = true) {
        val jpeg = wish?.let { if (stands) jpeg(it.shortSide, it.longSide, it.quality) else jpeg(it.longSide, it.shortSide, it.quality) }
        makes(
            number,
            jpeg?.let {
                {
                    while (isActive) {
                        node.feed.give(picture = it, of = number, age = 0.01)
                        delay(40)
                    }
                }
            },
        )
    }

    protected fun sound(number: Int, rate: Int) = makes(
        number,
        if (rate == 0) {
            null
        } else {
            {
                val began = Tick.now
                var at = 0
                while (isActive) {
                    val due = (began.age * rate).toInt()
                    node.feed.give(sound = ShortArray(due - at) { (9000 * sin(2 * PI * 440 * (at + it) / rate)).toInt().toShort() }, of = number)
                    at = due
                    delay(20)
                }
            }
        },
    )

    protected fun measure(number: Int, wish: SensorWish?, sample: IntArray) = makes(
        number,
        wish?.let {
            {
                while (isActive) {
                    node.feed.give(sample = sample, of = number)
                    delay(1000L / it.rate)
                }
            }
        },
    )

    protected companion object {
        fun jpeg(width: Int, height: Int, quality: Int = 75): ByteArray {
            val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            picture.createGraphics().apply {
                color = Color(0.2f, 0.6f, 0.5f)
                fillRect(0, 0, width, height / 2)
                dispose()
            }
            val bytes = ByteArrayOutputStream()
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            ImageIO.createImageOutputStream(bytes).use { stream ->
                writer.output = stream
                val how = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality / 100f
                }
                writer.write(null, IIOImage(picture, null, null), how)
            }
            writer.dispose()
            return bytes.toByteArray()
        }
    }
}
