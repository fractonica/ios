package org.fractonica.clock.stories

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * An MP4 file's boxes, as far as a story needs them.
 *
 * The system writes a movie with its table of contents at the end, and with a word of the system it was made on. A story is laid
 * out to play while it is still being fetched, and nothing but picture and sound is in it: where and with what it was filmed is
 * not.
 */
internal object MovieFile {
    private class Box(val type: String, val start: Long, val size: Long, val head: Int) {
        val end: Long get() = start + size
        val body: Long get() = start + head
    }

    /** The boxes that hold others on the way to the tables. */
    private val holders = setOf("moov", "trak", "mdia", "minf", "stbl")

    /** What says where, when and with what. */
    private val words = setOf("meta", "udta")

    /**
     * Writes the movie `from` to `to`, its table first and without such words. Answers how many pictures it has.
     *
     * @throws IOException where the file is no such movie, or cannot be written.
     */
    fun layOut(from: File, to: File): Int = RandomAccessFile(from, "r").use { source ->
        val input = source.channel
        val boxes = boxes(input.size()) { at, bytes -> input.read(bytes, at) }
        val old = boxes.firstOrNull { it.type == "moov" } ?: throw IOException("the movie has no table")
        val rest = boxes.filter { it.type != "moov" && it.type != "free" && it.type != "skip" && it.type !in words }
        val table = without(read(input, old))
        // Where each box goes: the kind of file first, then the table, then the rest.
        val first = rest.filter { it.type == "ftyp" }
        val others = rest - first.toSet()
        var at = first.sumOf { it.size } + table.limit()
        val moves = others.map { box -> (box.start until box.end) to (at - box.start).also { at += box.size } }
        val pictures = move(table) { place ->
            place + (moves.firstOrNull { place in it.first }?.second ?: throw IOException("the movie's table is wrong"))
        }
        to.delete()
        RandomAccessFile(to, "rw").use { made ->
            val output = made.channel
            first.forEach { copy(input, it, output) }
            while (table.hasRemaining()) output.write(table)
            others.forEach { copy(input, it, output) }
        }
        pictures
    }

    private fun copy(input: FileChannel, box: Box, output: FileChannel) {
        var at = box.start
        while (at < box.end) {
            val count = input.transferTo(at, box.end - at, output)
            if (count <= 0) throw IOException("the movie ends too soon")
            at += count
        }
    }

    private fun read(input: FileChannel, box: Box): ByteBuffer {
        if (box.size > 256L shl 20) throw IOException("the movie's table is too large")
        val bytes = ByteBuffer.allocate(box.size.toInt())
        while (bytes.hasRemaining()) if (input.read(bytes, box.start + bytes.position()) < 0) throw IOException("the movie ends too soon")
        bytes.flip()
        return bytes
    }

    private fun boxes(end: Long, start: Long = 0, read: (Long, ByteBuffer) -> Unit): List<Box> {
        val found = ArrayList<Box>()
        var at = start
        while (at + 8 <= end) {
            val head = ByteBuffer.allocate(16)
            head.limit(minOf(16, end - at).toInt())
            read(at, head)
            val short = head.getInt(0).toLong() and 0xFFFFFFFF
            val type = String(head.array(), 4, 4, Charsets.ISO_8859_1)
            val size = if (short == 1L) head.getLong(8) else if (short == 0L) end - at else short
            val length = if (short == 1L) 16 else 8
            if (size < length || at + size > end) throw IOException("the movie's boxes are wrong")
            found += Box(type, at, size, length)
            at += size
        }
        return found
    }

    private fun boxes(within: ByteBuffer, box: Box): List<Box> = boxes(box.end, box.body) { at, bytes ->
        bytes.put(within.duplicate().apply { position(at.toInt()).limit(at.toInt() + bytes.limit()) })
    }

    private fun whole(table: ByteBuffer) = Box("moov", 0, table.limit().toLong(), 8)

    /** The table without the [words]. */
    private fun without(table: ByteBuffer): ByteBuffer {
        fun kept(box: Box): ByteArray {
            val own = ByteArray(box.size.toInt()).also { table.duplicate().apply { position(box.start.toInt()) }.get(it) }
            if (box.type !in holders) return own
            val inner = boxes(table, box).filter { it.type !in words }.map(::kept)
            return ByteBuffer.allocate(8 + inner.sumOf { it.size }).apply {
                putInt(limit())
                put(own, 4, 4)
                inner.forEach(::put)
            }.array()
        }
        return ByteBuffer.wrap(kept(whole(table)))
    }

    /** Tells the table where its pictures and sounds lie now, and answers how many pictures there are. */
    private fun move(table: ByteBuffer, to: (Long) -> Long): Int {
        var pictures = 0
        fun walk(box: Box, isPicture: Boolean) {
            // In each of these: a version and flags (4 bytes), then what it holds.
            val body = box.body.toInt() + 4
            when (box.type) {
                "stco" -> repeat(table.getInt(body)) {
                    val at = body + 4 + 4 * it
                    val place = to(table.getInt(at).toLong() and 0xFFFFFFFF)
                    if (place > 0xFFFFFFFF) throw IOException("the movie is too large")
                    table.putInt(at, place.toInt())
                }
                "co64" -> repeat(table.getInt(body)) { table.putLong(body + 4 + 8 * it, to(table.getLong(body + 4 + 8 * it))) }
                "stsz" -> if (isPicture) pictures = table.getInt(body + 4)
                in holders -> {
                    val inner = boxes(table, box)
                    // A track's handler says what it is: a version and flags, four bytes of nothing, and the word.
                    val word = inner.firstOrNull { it.type == "hdlr" }?.let { table.getInt(it.body.toInt() + 8) }
                    inner.forEach { walk(it, if (word != null) word == VIDEO else isPicture) }
                }
            }
        }
        walk(whole(table), isPicture = false)
        return pictures
    }

    /** `vide` */
    private const val VIDEO = 0x76696465
}
