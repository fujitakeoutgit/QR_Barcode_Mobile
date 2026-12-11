package com.qrbarcode.mobile.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.qrbarcode.mobile.data.ContentType

fun ContentType.icon(): ImageVector = when (this) {
    ContentType.URL -> Icons.Outlined.Link
    ContentType.TEXT -> Icons.Outlined.Title
    ContentType.CONTACT -> Icons.Outlined.Person
    ContentType.EMAIL -> Icons.Outlined.Email
    ContentType.PHONE -> Icons.Outlined.Phone
    ContentType.SMS -> Icons.Outlined.Sms
    ContentType.GEO -> Icons.Outlined.Place
    ContentType.CALENDAR -> Icons.Outlined.CalendarMonth
    ContentType.WIFI -> Icons.Outlined.Wifi
    ContentType.PRODUCT -> Icons.Outlined.ShoppingCart
    ContentType.BARCODE -> Icons.Outlined.ViewWeek
    ContentType.FIDUCIAL -> Icons.Outlined.ViewInAr
}

@Composable
fun TypeIcon(type: ContentType, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Icon(type.icon(), contentDescription = type.label, modifier = modifier.size(size))
}

@Composable
fun MenuButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Filled.Menu, contentDescription = "Menu") }
}

@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
}

/** A generated code drawn crisply on a white card. */
@Composable
fun CodeImageCard(bitmap: Bitmap, modifier: Modifier = Modifier, maxWidth: Dp = 300.dp) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.padding(12.dp).background(Color.White)) {
            Image(
                bitmap = image,
                contentDescription = "Code image",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None,
                modifier = Modifier
                    .widthIn(max = if (ratio > 1.5f) maxWidth + 40.dp else maxWidth * 0.8f)
                    .aspectRatio(ratio),
            )
        }
    }
}
