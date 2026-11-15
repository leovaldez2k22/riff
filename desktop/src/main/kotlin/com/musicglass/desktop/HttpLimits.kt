package com.musicglass.desktop

import java.io.InputStream

/** An error answer's body is read only this far; a page's own success reads keep their own limits. */
internal const val MAX_ERROR_BODY_BYTES=64*1024

/**
 * Reads at most [limit] bytes. Ported from the phone's readAtMost: an error body is never allowed to allocate a whole
 * page, while success paths keep their specific limits.
 */
internal fun InputStream.readAtMost(limit:Int):ByteArray {
    require(limit>=0)
    return readNBytes(limit)
}
