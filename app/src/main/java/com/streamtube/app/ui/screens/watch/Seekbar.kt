package com.streamtube.app.ui.screens.watch

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.streamtube.app.data.model.Chapter
import com.streamtube.app.data.model.StoryboardSet
import com.streamtube.app.data.services.Segment
import com.streamtube.app.util.Format

internal val SeekbarHeight = 36.dp

/**
 * The seek bar: played and buffered ranges, chapter gaps and SponsorBlock segments in their
 * category colours, on a rounded track that swells under the finger instead of having a thumb.
 */
@Composable
fun Seekbar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    segments: List<Segment>,
    chapters: List<Chapter>,
    onScrub: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    scrubMs: Long? = null,
    /** The controls are hidden: only a thin line on the bottom edge, which takes no touches. */
    resting: Boolean = false,
    /** The "most replayed" curve, 0..1; drawn over the bar while scrubbing. */
    heat: List<Float> = emptyList(),
    liveRail: Boolean = false,
) {
    val heatAlpha by animateFloatAsState(if (scrubMs != null && heat.isNotEmpty()) 1f else 0f, label = "heat")
    val heatPath = remember(heat) { androidx.compose.ui.graphics.Path() }
    val shapePath = remember { androidx.compose.ui.graphics.Path() }
    val rest = if (resting) 1f else 0f
    val accent = if (liveRail) Color(0xFFFF284F) else MaterialTheme.colorScheme.primary
    val glow = com.streamtube.app.ui.theme.StreamTubeTheme.extra.glow
    val dur = durationMs.coerceAtLeast(1)
    val seek by rememberUpdatedState(onSeek)
    val drag = remember { longArrayOf(0L) }
    val latestDur by rememberUpdatedState(dur)
    val trackHeight by animateDpAsState(if (scrubMs != null) 8.dp else if (resting) 2.5.dp else 4.dp, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 600f), label = "track")

    Canvas(
        modifier
            .fillMaxWidth()
            .height(if (liveRail && !resting) 44.dp else SeekbarHeight)
            .then(if (resting || durationMs <= 0) Modifier else Modifier.semantics {
                contentDescription = if (liveRail) "Rewind live stream" else "Seek video"
                progressBarRangeInfo = ProgressBarRangeInfo((positionMs.toFloat() / dur).coerceIn(0f, 1f), 0f..1f)
                setProgress { fraction ->
                    seek((fraction.coerceIn(0f, 1f) * dur).toLong())
                    true
                }
            })
            .pointerInput(resting) {
                if (!resting) detectTapGestures { o -> seek((o.x / size.width * latestDur).toLong().coerceIn(0, latestDur)) }
            }
            .pointerInput(resting) {
                if (!resting) detectHorizontalDragGestures(
                    onDragStart = { o -> drag[0] = (o.x / size.width * latestDur).toLong().coerceIn(0, latestDur); onScrub(drag[0]) },
                    onDragEnd = { seek(drag[0].coerceIn(0L, latestDur)); onScrub(null) },
                    onDragCancel = { onScrub(null) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        drag[0] = (change.position.x / size.width * latestDur).toLong().coerceIn(0, latestDur)
                        onScrub(drag[0])
                    },
                )
            }
    ) {
        val h = trackHeight.toPx()
        val y = (size.height / 2 - h / 2).let { it + (size.height - h - it) * rest }
        val w = size.width
        val shown = (scrubMs ?: positionMs).toFloat() / dur
        val gap = 2.dp.toPx()
        val chapterStarts = chapters.map { it.startSec * 1000f / dur }.filter { it > 0.002f && it < 0.998f }

        fun bar(from: Float, to: Float, color: androidx.compose.ui.graphics.Brush) {
            var start = from * w
            val end = to * w
            if (end <= start) return
            // Leave a small gap where a chapter starts, like YouTube.
            val cuts = chapterStarts.map { it * w }.filter { it > start && it < end }
            for (c in cuts) {
                if (c - gap / 2 > start) drawRect(color, Offset(start, y), Size(c - gap / 2 - start, h))
                start = c + gap / 2
            }
            if (end > start) drawRect(color, Offset(start, y), Size(end - start, h))
        }

        if (heatAlpha > 0f && heat.size > 1) {
            val tall = 26.dp.toPx() * heatAlpha
            heatPath.reset()
            heatPath.moveTo(0f, y)
            heat.forEachIndexed { i, v ->
                val x = (i + 0.5f) / heat.size * w
                val top = y - v * tall
                if (i == 0) heatPath.lineTo(x, top) else {
                    val px = (i - 0.5f) / heat.size * w
                    val pTop = y - heat[i - 1] * tall
                    heatPath.cubicTo((px + x) / 2, pTop, (px + x) / 2, top, x, top)
                }
            }
            heatPath.lineTo(w, y)
            heatPath.close()
            drawPath(heatPath, Color.White.copy(alpha = 0.45f * heatAlpha))
        }
        val round = CornerRadius(h / 2 * (1f - rest))
        shapePath.reset()
        shapePath.addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, y, w, y + h, round))
        // The bar is a tube: a dark stroke around it, and light along its upper side.
        if (!resting) { val o = 1.2.dp.toPx(); drawRoundRect(Color.Black.copy(alpha = 0.38f), Offset(-o, y - o), Size(w + o * 2, h + o * 2), CornerRadius(h / 2 + o)) }
        clipPath(shapePath) {
        bar(0f, 1f, SolidColor(Color.White.copy(alpha = 0.26f)))
        bar(0f, (bufferedMs.toFloat() / dur).coerceIn(0f, 1f), SolidColor(Color.White.copy(alpha = 0.36f)))
        val done = shown.coerceIn(0f, 1f)
        bar(0f, done, if (resting || liveRail) SolidColor(accent) else androidx.compose.ui.graphics.Brush.horizontalGradient(glow, 0f, (done * w).coerceAtLeast(1f)))
        for (seg in segments) {
            val c = Color(seg.category.color)
            if (seg.isHighlight) {
                val x = seg.startMs.toFloat() / dur * w
                drawRoundRect(c, Offset(x - 2.dp.toPx(), y - 1.dp.toPx()), Size(4.dp.toPx(), h + 2.dp.toPx()), CornerRadius(2.dp.toPx()))
            } else {
                val x0 = seg.startMs.toFloat() / dur * w
                val x1 = seg.endMs.toFloat() / dur * w
                drawRect(c.copy(alpha = 0.9f), Offset(x0, y), Size((x1 - x0).coerceAtLeast(2f), h))
            }
        }
        if (!resting) {
            drawRect(Color.White.copy(alpha = 0.34f), Offset(0f, y), Size(done * w, h * 0.36f))
            drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y + h * 0.7f), Size(w, h * 0.3f))
        }
        }
        if (!resting && w > 0f) {
            val point = Offset(shown.coerceIn(0f, 1f) * w, size.height / 2)
            // The knob has the double stroke of the other controls: dark, white, dark, and a bead lit from above.
            val radius = if (scrubMs == null) 6.5.dp.toPx() else 9.dp.toPx()
            drawCircle(accent.copy(alpha = 0.26f), radius * 1.55f, point)
            drawCircle(Color.Black.copy(alpha = 0.5f), radius + 1.dp.toPx(), point)
            drawCircle(Color.White, radius, point)
            drawCircle(Color(0xFF14161C), radius * 0.74f, point)
            drawCircle(accent, radius * 0.54f, point)
            drawCircle(Color.White.copy(alpha = 0.55f), radius * 0.16f, point + Offset(-radius * 0.17f, -radius * 0.2f))
        }
    }
}

/** The preview bubble above the seek bar while scrubbing: storyboard frame, time, chapter. */
@Composable
fun ScrubPreview(
    scrubMs: Long,
    durationMs: Long,
    storyboards: List<StoryboardSet>,
    chapters: List<Chapter>,
    showThumbnail: Boolean,
    modifier: Modifier = Modifier,
    live: Boolean = false,
) {
    val board = remember(storyboards) { storyboards.filter { it.frameWidth > 0 }.minByOrNull { kotlin.math.abs(it.frameWidth - 200) } }
    val chapter = chapters.lastOrNull { it.startSec * 1000 <= scrubMs }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showThumbnail && board != null) {
            StoryboardFrame(board, scrubMs, Modifier.clip(RoundedCornerShape(8.dp)).border(1.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(8.dp)))
            Box(Modifier.height(6.dp))
        }
        if (chapter != null) {
            Text(
                chapter.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
            )
        }
        Text(if (live) "-" + Format.position((durationMs - scrubMs).coerceAtLeast(0)) else Format.position(scrubMs), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The last few preview sheets: at some megabytes each, keeping them all would fill the memory. */
private val sheetCache = object : android.util.LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

@Composable
private fun StoryboardFrame(board: StoryboardSet, positionMs: Long, modifier: Modifier) {
    val perPage = (board.framesPerPageX * board.framesPerPageY).coerceAtLeast(1)
    val index = if (board.durationPerFrameMs > 0) (positionMs / board.durationPerFrameMs).toInt().coerceIn(0, (board.totalCount - 1).coerceAtLeast(0)) else 0
    val page = (index / perPage).coerceIn(0, board.urls.lastIndex.coerceAtLeast(0))
    val inPage = index % perPage
    val url = board.urls.getOrNull(page)
    val context = LocalContext.current
    val image by produceState(url?.let { sheetCache[it] }, url) {
        if (url == null || sheetCache[url] != null) { value = url?.let { sheetCache[it] }; return@produceState }
        val req = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        val r = SingletonImageLoader.get(context).execute(req)
        if (r is SuccessResult) {
            val bmp = r.image.toBitmap().asImageBitmap()
            sheetCache.put(url, bmp)
            value = bmp
        }
    }
    val w = 160.dp
    val h = w * board.frameHeight / board.frameWidth.coerceAtLeast(1)
    Canvas(modifier.size(w, h).background(Color.Black)) {
        val img = image ?: return@Canvas
        val col = inPage % board.framesPerPageX
        val row = inPage / board.framesPerPageX
        val fw = img.width / board.framesPerPageX
        val fh = img.height / board.framesPerPageY
        drawImage(img, IntOffset(col * fw, row * fh), IntSize(fw, fh), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
    }
}

