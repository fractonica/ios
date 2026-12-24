package org.fractonica.instruments

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.fractonica.link.attempt
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue

/** What a file kept of an earlier run; `null` when it is not there, or cannot be read. */
internal fun File.kept(): JSONValue? = attempt { if (exists()) JSONValue.parse(readBytes()) else null }

/** Keeps [json] for the next run, whole or not at all; `null` keeps nothing. */
internal fun File.keep(json: JSONObject?) {
    attempt {
        if (json == null) return@attempt delete()
        absoluteFile.parentFile?.mkdirs()
        val written = resolveSibling("$name.new")
        written.writeText(json.text)
        Files.move(written.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
