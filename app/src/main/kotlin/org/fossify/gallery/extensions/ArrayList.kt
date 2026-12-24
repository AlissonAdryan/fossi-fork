package org.fossify.gallery.extensions

import org.fossify.gallery.helpers.*
import org.fossify.gallery.models.Medium

private const val ALL_MEDIA_TYPES_MASK =
    TYPE_IMAGES or TYPE_VIDEOS or TYPE_GIFS or TYPE_RAWS or TYPE_SVGS or TYPE_PORTRAITS

fun ArrayList<Medium>.getDirMediaTypes(): Int {
    var types = 0
    for (i in 0 until size) {
        types = types or get(i).type
        if (types and ALL_MEDIA_TYPES_MASK == ALL_MEDIA_TYPES_MASK) {
            return ALL_MEDIA_TYPES_MASK
        }
    }
    return types and ALL_MEDIA_TYPES_MASK
}
