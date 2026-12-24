package org.fossify.gallery.helpers

import android.view.View
import android.view.ViewStub

/**
 * Inflates [stub] the first time [view] is read. Use [viewOrNull] for everything that should not cause the inflation.
 */
class LazyViewStub<T : View>(private val stub: ViewStub, private val onInflated: (T) -> Unit = {}) {
    var viewOrNull: T? = null
        private set

    val view: T
        get() = viewOrNull ?: inflate()

    @Suppress("UNCHECKED_CAST")
    private fun inflate(): T {
        val inflated = stub.inflate() as T
        viewOrNull = inflated
        onInflated(inflated)
        return inflated
    }
}
