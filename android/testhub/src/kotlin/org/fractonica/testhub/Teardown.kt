package org.fractonica.testhub

import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

/**
 * What a test undoes when it ends, also when it fails: the last thing first. `@get:Rule val teardown = Teardown()`, then
 * `teardown.add { link.stop() }` or `teardown.closing(TestHub())`.
 */
class Teardown : ExternalResource() {
    private val blocks = ArrayDeque<suspend () -> Unit>()

    fun add(block: suspend () -> Unit) = blocks.addFirst(block)

    fun <T : AutoCloseable> closing(resource: T): T = resource.also { add { it.close() } }

    override fun after() {
        val failures = blocks.mapNotNull { block -> runCatching { runBlocking { block() } }.exceptionOrNull() }
        blocks.clear()
        failures.firstOrNull()?.let { throw it }
    }
}
