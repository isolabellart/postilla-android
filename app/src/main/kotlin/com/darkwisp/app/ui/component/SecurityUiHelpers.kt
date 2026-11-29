package com.darkwisp.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val POSTILLA_PRIVACY_URL =
    "https://github.com/isolabellart/postilla-android/blob/main/docs/PRIVACY.md"

/** Allows only standard external web URLs when opening links via system handlers. */
fun isSafeExternalWebUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
    return (parsed.scheme == "https" || parsed.scheme == "http") && parsed.host.isNotBlank()
}

/** Remote images must use HTTPS (or .onion over Tor), never cleartext clearnet HTTP. */
fun isSafeImageModelUrl(rawUrl: String): Boolean {
    val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return false
    return parsed.isHttps || (parsed.scheme == "http" && parsed.host.endsWith(".onion", ignoreCase = true))
}

fun safeOpenUri(uriHandler: UriHandler, rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (!isSafeExternalWebUrl(trimmed)) return false
    return runCatching { uriHandler.openUri(trimmed) }.isSuccess
}

@Composable
fun AutoLoadAsyncImage(
    model: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    placeholderText: String = "Tap to load image",
    onClickWhenLoaded: (() -> Unit)? = null
) {
    if (!isSafeImageModelUrl(model)) return
    val autoLoad = LocalMediaSettings.current.autoLoadMedia
    var userRequestedLoad by remember(model) { mutableStateOf(false) }

    if (autoLoad || userRequestedLoad) {
        val imageModifier = if (onClickWhenLoaded != null) {
            modifier.clickable(onClick = onClickWhenLoaded)
        } else {
            modifier
        }
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = imageModifier
        )
    } else {
        Box(
            modifier = modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { userRequestedLoad = true }
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = placeholderText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
