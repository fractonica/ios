package org.fractonica.clock.stories

import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.BlobType

/** One file of an entry as it is shown: a video comes with its still, and a still is not shown on its own. */
data class ShownBlob(
    val blob: BlobRef,
    /** A video's still (the blob its `poster` names), when the entry lists it. */
    val poster: BlobRef? = null,
) {
    val isVideo: Boolean get() = BlobType.role(blob.type) == "video"
    val isVoice: Boolean get() = BlobType.role(blob.type) == "audio"

    /**
     * Which camera's it is, or what kind of copy, when its name says so: `front`, `back`, a time-lapse's camera, `reversed`. The
     * oldest entries add the Flavon it was taken at (`front@-1`), which is left out, and a story's own name (`reel`, `call`)
     * says nothing.
     */
    val caption: String?
        get() = blob.name?.split("@")?.firstOrNull(String::isNotEmpty)?.takeIf { it != "reel" && it != "call" && "." !in it }
}

/** The files to show, in their order: each video with its still, and no still by itself (role `poster`, or named by a video as its own). */
val List<BlobRef>.shown: List<ShownBlob>
    get() {
        val stills = mapNotNullTo(HashSet()) { it.poster }
        return filter { it.role != "poster" && it.hash !in stills }
            .map { blob -> ShownBlob(blob, poster = blob.poster?.let { hash -> firstOrNull { it.hash == hash } }) }
    }

/** Without `blob`, and without its still if it is a video's. */
fun List<BlobRef>.removing(blob: BlobRef): List<BlobRef> = filter { it.hash != blob.hash && it.hash != blob.poster }
