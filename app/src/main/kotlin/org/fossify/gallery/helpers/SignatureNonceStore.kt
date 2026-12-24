package org.fossify.gallery.helpers

import java.util.concurrent.ConcurrentHashMap

object SignatureNonceStore {
    private val revisions = ConcurrentHashMap<String, Int>()

    fun getRevision(path: String): Int = revisions[path] ?: 0

    fun bump(path: String): Int {
        return revisions.compute(path) { _, prev -> (prev ?: 0) + 1 } ?: 1
    }

    fun clear() {
        revisions.clear()
    }
}
