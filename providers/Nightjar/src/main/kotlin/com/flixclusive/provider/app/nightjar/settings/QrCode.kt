package com.flixclusive.provider.app.nightjar.settings

import android.graphics.Bitmap
import android.graphics.Color.BLACK
import android.graphics.Color.WHITE
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

// Dark on white in either theme, because many cameras cannot read the reverse.
// Not a Canvas: debug builds of the app lack the class that DrawScope calls need.
@Composable
internal fun QrCode(content: String) {
    val code =
        remember(content) {
            val matrix = Encoder.encode(content, ErrorCorrectionLevel.M).matrix
            val pixels = IntArray(matrix.width * matrix.height) { if (matrix.get(it % matrix.width, it / matrix.width).toInt() == 1) BLACK else WHITE }
            Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    Image(
        bitmap = code,
        contentDescription = "QR code of the invite",
        filterQuality = FilterQuality.None,
        modifier = Modifier.background(Color.White, RoundedCornerShape(16.dp)).padding(20.dp).size(180.dp),
    )
}
