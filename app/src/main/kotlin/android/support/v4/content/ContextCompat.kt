@file:Suppress("PackageNaming", "InvalidPackageDeclaration")

package android.support.v4.content

import android.content.Context
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes

/**
 * The pattern lock library used by Fossify Commons was never migrated to AndroidX, this is the only function it calls
 * from the old support library. Providing it is enough to build without Jetifier and without shipping the old library.
 */
@Suppress("unused")
object ContextCompat {
    @JvmStatic
    @ColorInt
    fun getColor(context: Context, @ColorRes id: Int): Int = context.getColor(id)
}
