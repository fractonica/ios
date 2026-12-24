package org.fractonica.link.records

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File

/** What SQLite said when it refused something. */
class SQLiteError(override val message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * One open SQLite database: the library that comes with the app (the same on every phone), and only what the record store needs
 * of it. For one thread at a time: the store that owns it sees to that.
 */
internal class SQLiteDatabase(file: File?) : AutoCloseable {
    private val connection: SQLiteConnection = telling { BundledSQLiteDriver().open(file?.path ?: ":memory:") }
    private val statements = HashMap<String, SQLiteStatement>()

    init {
        query("PRAGMA busy_timeout = 5000") { }
    }

    override fun close() {
        statements.values.forEach { it.close() }
        statements.clear()
        connection.close()
    }

    /** Runs statements that take no values, one after another: the schema, a pragma. */
    fun execute(vararg statements: String) = telling {
        for (sql in statements) connection.prepare(sql).use { it.step() }
    }

    /** Runs one statement to its end. A value is a String, a Long, a Double, a Boolean (1 or 0) or `null`. */
    fun run(sql: String, vararg values: Any?) {
        query(sql, *values) { }
    }

    /** The rows a statement answers, each read by [read]. */
    fun <T> query(sql: String, vararg values: Any?, read: (SQLiteStatement) -> T): List<T> = telling {
        val statement = statements.getOrPut(sql) { connection.prepare(sql) }
        try {
            values.forEachIndexed { offset, value -> statement.bind(offset + 1, value) }
            buildList { while (statement.step()) add(read(statement)) }
        } finally {
            statement.reset()
            statement.clearBindings()
        }
    }

    /** The first row of an answer, if it has one. */
    fun <T> first(sql: String, vararg values: Any?, read: (SQLiteStatement) -> T): T? = query(sql, *values, read = read).firstOrNull()

    /** Runs [body] as one transaction: all of it is kept, or none. */
    fun <T> transaction(body: () -> T): T {
        execute("BEGIN IMMEDIATE")
        try {
            return body().also { execute("COMMIT") }
        } catch (error: Throwable) {
            try {
                execute("ROLLBACK")
            } catch (_: SQLiteError) {
                // SQLite had ended the transaction itself. What went wrong first is what is told.
            }
            throw error
        }
    }

    private fun SQLiteStatement.bind(index: Int, value: Any?) = when (value) {
        null -> bindNull(index)
        is String -> bindText(index, value)
        is Long -> bindLong(index, value)
        is Double -> bindDouble(index, value)
        is Boolean -> bindLong(index, if (value) 1 else 0)
        else -> throw IllegalArgumentException("no SQLite value for ${value::class}")
    }

    // The library's own exception is another class on Android than on the JVM this is compiled for; a runtime exception it is on both.
    private inline fun <T> telling(body: () -> T): T = try {
        body()
    } catch (error: RuntimeException) {
        throw SQLiteError("SQLite: ${error.message}", error)
    }
}

internal fun SQLiteStatement.optionalText(column: Int): String? = if (isNull(column)) null else getText(column)
