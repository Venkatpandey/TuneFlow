package com.tuneflow.core.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Size
import kotlin.math.roundToInt

@Composable
fun rememberArtworkRequest(
    data: Any?,
    width: Dp,
    height: Dp = width,
    requestSizePx: Int? = null,
): ImageRequest {
    val context = LocalContext.current
    val motion = LocalTuneFlowMotion.current
    val widthPx = remember(width) { width.roundToPxSize() }
    val heightPx = remember(height) { height.roundToPxSize() }

    return remember(data, context, widthPx, heightPx, requestSizePx, motion.enabled) {
        ImageRequest.Builder(context)
            .data(data)
            .crossfade(motion.enabled)
            .size(
                Size(
                    width = requestSizePx ?: widthPx,
                    height = requestSizePx ?: heightPx,
                ),
            )
            .build()
    }
}

@Composable
fun TuneFlowArtwork(
    model: Any?,
    contentDescription: String?,
    width: Dp,
    height: Dp = width,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alpha: Float = 1f,
    placeholderText: String? = null,
    fallbackPainterResId: Int? = null,
    fallbackPadding: Dp = 18.dp,
    requestSizePx: Int? = null,
) {
    val request =
        rememberArtworkRequest(
            data = model,
            width = width,
            height = height,
            requestSizePx = requestSizePx,
        )

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alpha = alpha,
        loading = {
            ArtworkPlaceholder(
                placeholderText = placeholderText,
                fallbackPainterResId = fallbackPainterResId,
                fallbackPadding = fallbackPadding,
            )
        },
        error = {
            ArtworkPlaceholder(
                placeholderText = placeholderText,
                fallbackPainterResId = fallbackPainterResId,
                fallbackPadding = fallbackPadding,
            )
        },
    )
}

@Composable
fun TuneFlowTrackArtwork(
    artworkUrl: String?,
    modifier: Modifier = Modifier,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    Box(modifier = modifier.size(48.dp).clip(TuneFlowShapes.artwork)) {
        TuneFlowArtwork(
            model = artworkUrl,
            contentDescription = null,
            width = 48.dp,
            height = 48.dp,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            fallbackPainterResId = R.drawable.ic_tuneflow_brand_v2,
            fallbackPadding = 6.dp,
            requestSizePx = 128,
        )
        overlay?.invoke(this)
    }
}

@Composable
fun BoxScope.ArtworkPlaceholder(
    placeholderText: String? = null,
    fallbackPainterResId: Int? = null,
    fallbackPadding: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            fallbackPainterResId != null -> {
                Image(
                    painter = painterResource(id = fallbackPainterResId),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
                    modifier = Modifier.fillMaxSize().padding(fallbackPadding),
                )
            }

            !placeholderText.isNullOrBlank() -> {
                Text(
                    text = placeholderText.take(2).uppercase(),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            else -> {
                Text(
                    text = "TF",
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

private fun Dp.roundToPxSize(): Int = (value * DENSITY_BASELINE).roundToInt().coerceAtLeast(1)

private const val DENSITY_BASELINE = 3f
