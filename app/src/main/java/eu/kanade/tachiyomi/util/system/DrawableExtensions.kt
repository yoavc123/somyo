package eu.kanade.tachiyomi.util.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.toBitmap
import coil3.size.ScaleDrawable
import eu.kanade.tachiyomi.R

fun Drawable.getBitmapOrNull(): Bitmap? = when (this) {
    is BitmapDrawable -> bitmap
    is ScaleDrawable -> child.toBitmap()
    else -> null
}

// KMK -->
internal fun Context.getAppLogoBitmap(): Bitmap = checkNotNull(getDrawable(R.drawable.ic_somyo_logo)).toBitmap()
// KMK <--
