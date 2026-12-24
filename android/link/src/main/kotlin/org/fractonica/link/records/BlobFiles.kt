package org.fractonica.link.records

import org.fractonica.link.attempt
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * The files of records, on this device: each named by the SHA-256 of its bytes, as on a hub (spec 12 §12.5).
 *
 * Two folders. [root] holds what was made here and must not be lost. [cache] holds what a hub can give again: originals fetched
 * to be looked at, and thumbnails. The system may empty [cache]; nothing breaks when it does.
 *
 * Every function here reads or writes the disk: call them off the main thread.
 */
data class BlobFiles(val root: File, val cache: File) {
    private fun name(hash: String, type: String) = "${hash.take(2)}/$hash.${BlobType.fileExtension(type)}"

    /** Where a file made here is kept. */
    fun ownURL(hash: String, type: String): File = root.resolve(name(hash, type))

    /** Where an original fetched from a hub is kept. */
    fun fetchedURL(hash: String, type: String): File = cache.resolve("originals/" + name(hash, type))

    /** Where a thumbnail from a hub is kept; they are JPEG. */
    fun thumbnailURL(hash: String, size: Int): File = cache.resolve("thumbs/${hash.take(2)}/$hash-$size.jpg")

    /** The whole file on this device, if it is here. */
    fun localURL(blob: BlobRef): File? = localURL(blob.hash, blob.type)

    fun localURL(hash: String, type: String): File? = listOf(ownURL(hash, type), fetchedURL(hash, type)).firstOrNull { it.exists() }

    /** The thumbnail on this device, if it is here. */
    fun localThumbnail(hash: String, size: Int): File? = thumbnailURL(hash, size).takeIf { it.exists() }

    /** Keeps bytes made here and answers their reference for a record. */
    fun add(
        data: ByteArray, type: String, role: String? = null, name: String? = null, width: Int? = null, height: Int? = null, duration: Double? = null,
    ): BlobRef {
        val hash = SHA256Text.hex(of = data)
        val file = ownURL(hash, type)
        if (!file.exists()) file.writeAtomically(data)
        return BlobRef(hash, type, data.size.toLong(), role ?: BlobType.role(type), name, width, height, duration)
    }

    /**
     * Keeps a file made here and answers its reference for a record: a video is hashed in pieces and moved to its place, never held
     * whole in memory. The file at [fileAt] is gone afterwards (moved, or removed when the same bytes were kept already).
     */
    fun add(
        fileAt: File, type: String, role: String? = null, name: String? = null, width: Int? = null, height: Int? = null, duration: Double? = null,
        poster: String? = null,
    ): BlobRef {
        val hash = SHA256Text.hex(ofFileAt = fileAt)
        val size = fileAt.length()
        move(fileAt, ownURL(hash, type))
        return BlobRef(hash, type, size, role ?: BlobType.role(type), name, width, height, duration, poster)
    }

    /**
     * Removes a file made here that no record came to name: a story that was filmed and not kept. A file a record names is never to
     * be removed this way: the hub may not have it yet.
     */
    fun removeOwn(blob: BlobRef) {
        ownURL(blob.hash, blob.type).delete()
    }

    /**
     * Moves a finished download to its place, after checking that its bytes are the ones asked for. A file whose hash differs is
     * removed and refused.
     */
    fun keepFetched(file: File, hash: String, type: String): File {
        if (SHA256Text.hex(ofFileAt = file) != hash) {
            file.delete()
            throw IOException("The file’s bytes are not the ones that were asked for.")
        }
        return move(file, fetchedURL(hash, type))
    }

    /** Moves a finished thumbnail download to its place. */
    fun keepThumbnail(file: File, hash: String, size: Int): File = move(file, thumbnailURL(hash, size))

    private fun move(file: File, to: File): File {
        to.makeFolder()
        if (to.exists()) {
            file.delete()
        } else {
            // From another volume it is copied, under a name of its own first: a file is at its place whole or not at all.
            attempt { Files.move(file.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE) } ?: run {
                val copy = to.besides()
                try {
                    file.copyTo(copy)
                    Files.move(copy.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE)
                } finally {
                    copy.delete()
                }
                file.delete()
            }
        }
        return to
    }
}

internal fun File.makeFolder() {
    Files.createDirectories(absoluteFile.parentFile.toPath())
}

/** A name in the same folder that is this call's alone. */
private fun File.besides() = resolveSibling(".$name-${UUID.randomUUID()}")

/**
 * Writes a file whole or not at all: whoever reads it meanwhile, or after a crash, has the old bytes or the new ones. With
 * [ownerOnly] nobody else on the machine may read it, from its first byte on.
 */
internal fun File.writeAtomically(data: ByteArray, ownerOnly: Boolean = false) {
    makeFolder()
    val fresh = besides()
    try {
        fresh.createNewFile()
        if (ownerOnly) {
            fresh.setReadable(false, false)
            fresh.setWritable(false, false)
            fresh.setReadable(true, true)
            fresh.setWritable(true, true)
        }
        fresh.outputStream().use {
            it.write(data)
            it.fd.sync()
        }
        Files.move(fresh.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally {
        fresh.delete()
    }
}
