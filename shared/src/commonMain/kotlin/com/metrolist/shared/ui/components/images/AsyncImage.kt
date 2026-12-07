package com.metrolist.shared.ui.components.images

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Scale
import com.metrolist.shared.ui.components.computeArtworkSmartCropAlignment
import com.metrolist.shared.ui.components.rememberArtworkSmartMetrics
import com.metrolist.shared.ui.player.ShareMiniPlayerArtwork
import com.metrolist.shared.utils.isDesktop
import com.metrolist.shared.utils.rememberCachedArtworkPreview

@Composable
fun AsyncImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = if (contentScale == ContentScale.Crop) Alignment.TopCenter else Alignment.Center,
    shape: Shape? = null,
    error: Painter? = null,
    previewUrl: String? = null,
    saturation: Float = 1f,
    smartCrop: Boolean = true,
    portraitSafe: Boolean = false,
    onImageAspectRatio: ((Float) -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    val sizeResolver = rememberConstraintsSizeResolver()
    val preview = rememberCachedArtworkPreview(url, previewUrl)
    val decodeScale = if (contentScale == ContentScale.Fit || contentScale == ContentScale.Inside) Scale.FIT else Scale.FILL
    val request =
        remember(url, context, sizeResolver, decodeScale, preview) {
            ImageRequest
                .Builder(context)
                .data(url)
                .placeholderMemoryCacheKey(preview?.first)
                .error(preview?.second?.image)
                .size(sizeResolver)
                .scale(decodeScale)
                .crossfade(true)
                .build()
        }
    val painter = rememberAsyncImagePainter(model = request, contentScale = contentScale)
    val state by painter.state.collectAsState()
    val loadedImage = (state as? AsyncImagePainter.State.Success)?.result?.image
    LaunchedEffect(url, loadedImage, onImageAspectRatio) {
        val callback = onImageAspectRatio ?: return@LaunchedEffect
        val image = loadedImage ?: return@LaunchedEffect
        if (image.width > 0 && image.height > 0) {
            callback(image.width.toFloat() / image.height.toFloat())
        }
    }
    val smartMetrics =
        if (smartCrop && contentScale == ContentScale.Crop && !url.isNullOrBlank()) {
            rememberArtworkSmartMetrics(url, preparedImage = loadedImage, loadIfMissing = false)
        } else {
            null
        }
    var artworkSize by remember(url, smartCrop) { mutableStateOf(IntSize.Zero) }
    val smartAlignment =
        smartMetrics?.takeIf { it.isAnalyzed && artworkSize.width > 0 && artworkSize.height > 0 }?.let {
            computeArtworkSmartCropAlignment(
                it,
                artworkSize.width.toFloat(),
                artworkSize.height.toFloat(),
                portraitSafe = portraitSafe,
            )
        } ?: alignment
    ShareMiniPlayerArtwork(url, (state as? AsyncImagePainter.State.Success)?.result)
    val errorPainter = error.takeIf { state is AsyncImagePainter.State.Error }
    val showImage = state is AsyncImagePainter.State.Success || errorPainter != null

    val saturationFilter =
        remember(saturation) {
            if (saturation == 1f) {
                null
            } else {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
            }
        }

    Box(
        modifier =
            (if (shape != null) modifier.clip(shape) else modifier)
                .then(sizeResolver)
                .then(if (smartCrop) Modifier.onSizeChanged { artworkSize = it } else Modifier)
                .then(if (isDesktop) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else Modifier),
    ) {
        if (!url.isNullOrBlank() && !showImage && preview == null) {
            if (previewUrl != null && previewUrl != url) {
                AsyncImage(
                    previewUrl,
                    Modifier.fillMaxSize(),
                    contentScale = contentScale,
                    alignment = smartAlignment,
                    saturation = saturation,
                    smartCrop = false,
                )
            } else {
                ImageLoadingPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    animated = state !is AsyncImagePainter.State.Error,
                )
            }
        }
        Image(
            painter = errorPainter ?: painter,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
            alignment = smartAlignment,
            colorFilter = saturationFilter,
        )
    }
}
