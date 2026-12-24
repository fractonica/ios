package org.fractonica.instruments

import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.node.CameraWish
import org.fractonica.node.SensorWish
import org.fractonica.node.VibrationStep
import org.fractonica.testhub.Teardown
import org.junit.Rule

/** Runs a test and its models on one thread, as an app runs them on its main one. */
abstract class ModelTest {
    @get:Rule
    val teardown = Teardown()
    private val main = Executors.newSingleThreadExecutor { Thread(it, "main") }.asCoroutineDispatcher()
    protected val scope = CoroutineScope(SupervisorJob() + main)

    protected fun test(body: suspend CoroutineScope.() -> Unit) {
        teardown.add {
            scope.cancel()
            main.close()
        }
        runBlocking(main) { body() }
    }

    /** Undone on the models' thread. */
    protected fun after(block: suspend () -> Unit) = teardown.add { withContext(main) { block() } }

    /** Behind the instruments is nothing. */
    internal class NoDevices : LiveDevices {
        override val runsBoth = true
        override fun permission(instrument: LiveInstrument) = LivePermission.Allowed
        override suspend fun ask(instrument: LiveInstrument) = true
        override fun film(wishes: Map<LiveInstrument, CameraWish>) = Unit
        override fun hear(rate: Int) = Unit
        override fun measure(wishes: Map<LiveInstrument, SensorWish>) = Unit
        override fun shine(brightness: Double) = Unit
        override fun vibrate(step: VibrationStep?) = Unit
        override suspend fun settled() = Unit
    }
}
