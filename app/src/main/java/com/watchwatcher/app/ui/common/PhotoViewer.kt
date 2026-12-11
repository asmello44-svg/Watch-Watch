package com.watchwatcher.app.ui.common

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Job
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.watchwatcher.app.data.net.PictureUrls
import kotlinx.coroutines.launch

/** Largest zoom for a photo; product shots are fetched at about 2,000 px, so this stays sharp. */
private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** How a zoomed photo is shown: pinch scale, and the offset of its centre from the screen's centre. */
data class PhotoZoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    companion object {
        /** Keeps the photo covering the screen: it can't be panned past its own edges. */
        fun clamp(offset: Offset, scale: Float, width: Float, height: Float): Offset {
            val maxX = width * (scale - 1f) / 2f
            val maxY = height * (scale - 1f) / 2f
            return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
        }

        /**
         * Zooms by [factor] around [focus] (a screen point, e.g. between two fingers), so the part of the
         * photo under the fingers stays under them, then moves it by [pan].
         */
        fun zoomAround(z: PhotoZoom, factor: Float, focus: Offset, pan: Offset, width: Float, height: Float): PhotoZoom {
            val scale = (z.scale * factor).coerceIn(1f, MAX_ZOOM)
            val centre = Offset(width / 2f, height / 2f)
            val fromCentre = focus - centre
            val offset = fromCentre - (fromCentre - z.offset) * (scale / z.scale) + pan
            return PhotoZoom(scale, if (scale == 1f) Offset.Zero else clamp(offset, scale, width, height))
        }
    }
}

/**
 * A watch photo on its own, full screen: pinch or double-tap to zoom, drag to look around when
 * zoomed, and drag down (or tap ✕, or Back) to close.
 */
@Composable
fun PhotoViewer(imageUrl: String, title: String, onDismiss: () -> Unit) {
    if (!LocalTabInView.current) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var zoom by remember { mutableStateOf(PhotoZoom()) }
        var dismissDrag by remember { mutableFloatStateOf(0f) }
        val scope = rememberCoroutineScope()
        // The zoom or spring-back still playing; a new touch stops it, so the finger takes over.
        var moving by remember { mutableStateOf<Job?>(null) }
        val closeAfterPx = with(LocalDensity.current) { 120.dp.toPx() }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            // Read while drawing, not composing: dragging the photo down redraws, it doesn't rebuild.
            fun fade() = (dismissDrag / (h * 0.5f)).coerceIn(0f, 1f)

            fun animateTo(target: PhotoZoom) {
                val from = zoom
                moving?.cancel()
                moving = scope.launch {
                    animate(0f, 1f) { t, _ -> zoom = PhotoZoom(from.scale + (target.scale - from.scale) * t, lerp(from.offset, target.offset, t)) }
                }
            }

            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 1f - fade() * 0.7f)) })
            AsyncImage(
                model = if (isProductPhoto(imageUrl)) PictureUrls.sized(imageUrl, 2000) else imageUrl,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(w, h) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            moving?.cancel()
                            var draggingDown = false
                            do {
                                val event = awaitPointerEvent()
                                val fingers = event.changes.count { it.pressed }
                                val factor = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (zoom.scale > 1f || fingers > 1 || factor != 1f) {
                                    if (!draggingDown) zoom = PhotoZoom.zoomAround(zoom, factor, event.calculateCentroid(useCurrent = false), pan, w, h)
                                } else if (pan != Offset.Zero) {
                                    // One finger on an unzoomed photo: drag it down to close.
                                    draggingDown = true
                                    dismissDrag = (dismissDrag + pan.y).coerceAtLeast(0f)
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } while (event.changes.any { it.pressed })
                            if (dismissDrag > closeAfterPx) onDismiss()
                            else if (dismissDrag > 0f) moving = scope.launch { animate(dismissDrag, 0f) { v, _ -> dismissDrag = v } }
                        }
                    }
                    .pointerInput(w, h) {
                        detectTapGestures(
                            onDoubleTap = { at ->
                                animateTo(
                                    if (zoom.scale > 1f) PhotoZoom()
                                    else PhotoZoom.zoomAround(PhotoZoom(), DOUBLE_TAP_ZOOM, at, Offset.Zero, w, h),
                                )
                            },
                        )
                    }
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y + dismissDrag
                    },
            )
            Row(
                Modifier.fillMaxWidth().safeDrawingPadding().padding(8.dp).graphicsLayer { alpha = 1f - fade() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(onClick = onDismiss, colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)) {
                    Icon(Icons.Outlined.Close, "Close photo")
                }
            }
        }
    }
}
