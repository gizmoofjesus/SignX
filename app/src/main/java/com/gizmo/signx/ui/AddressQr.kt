package com.gizmo.signx.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.AnchorType
import androidx.wear.compose.foundation.CurvedAlignment
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.curvedText
import com.gizmo.signx.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun AddressQr(
    address: String,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val bitmap = remember(address) { qrBitmap(address, 240) }
    val addressColor = MaterialTheme.colorScheme.onBackground
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 8.dp, bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.qr_title),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(4.dp))
            Image(
                bitmap = bitmap,
                contentDescription = address,
                modifier = Modifier.size(128.dp),
            )
            Spacer(Modifier.height(6.dp))
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        }
        CurvedLayout(
            modifier = Modifier.fillMaxSize(),
            anchor = 90f,
            anchorType = AnchorType.Center,
            radialAlignment = CurvedAlignment.Radial.Outer,
            angularDirection = CurvedDirection.Angular.Reversed,
        ) {
            curvedText(
                text = address,
                maxSweepAngle = 200f,
                color = addressColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

private fun qrBitmap(text: String, size: Int): ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val image = ImageBitmap(size, size)
    val canvas = Canvas(image)
    val paint = Paint().apply { color = Color.White }
    canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    paint.color = Color.Black
    for (y in 0 until size) {
        for (x in 0 until size) {
            if (matrix.get(x, y)) {
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 1).toFloat(), (y + 1).toFloat(), paint)
            }
        }
    }
    return image
}
