@file:Suppress("ktlint:standard:function-naming")

package app.rujiu.android.chat.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import app.rujiu.android.design.components.RujiuAvatar
import app.rujiu.android.design.theme.LocalRujiuColors
import java.io.File

/**
 * Local avatar for chat rows and the chat header.
 *
 * Persona photos are imported into app-private storage, so decoding once per URI
 * and remembering the bitmap is cheap. When the URI is missing, blank or cannot
 * be decoded we fall back to the design-system monogram [RujiuAvatar].
 */
@Composable
internal fun ChatAvatar(
    name: String,
    avatarUri: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    if (avatarUri.isNullOrBlank()) {
        RujiuAvatar(name = name, size = size, modifier = modifier)
        return
    }
    val context = LocalContext.current
    val bitmap: ImageBitmap? =
        remember(avatarUri) {
            runCatching {
                fun open() =
                    when {
                        avatarUri.startsWith("content://") || avatarUri.startsWith("file://") -> {
                            context.contentResolver.openInputStream(avatarUri.toUri())
                        }

                        else -> {
                            File(avatarUri).takeIf { it.exists() }?.inputStream()
                        }
                    }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 256)
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                open()?.use { BitmapFactory.decodeStream(it, null, opts) }
            }.getOrNull()?.asImageBitmap()
        }
    if (bitmap == null) {
        RujiuAvatar(name = name, size = size, modifier = modifier)
    } else {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(LocalRujiuColors.current.accentSoft),
        )
    }
}
