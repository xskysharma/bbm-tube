package com.streamtube.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.intercept.Interceptor
import coil3.network.HttpException
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.size.Dimension

/**
 * YouTube lists send small, squeezed copies of a video's picture. These are the addresses of the
 * same picture from the largest down; not every video has the large ones.
 */
object Posters {
    private val VIDEO = Regex("^https://i\\d?\\.ytimg\\.com/vi(?:_webp)?/([\\w-]{11})/(?:maxres|hq|sd|mq|hq720|0)?(?:default|720)?(_live)?\\.(?:jpg|webp)(?:\\?.*)?$")
    /** Largest pictures already found missing, so a list doesn't ask twice. */
    private val missing: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    /** What to try for a picture drawn [widthPx] wide, best first. The list's own picture is always the last. */
    fun candidates(url: String, widthPx: Int): List<String> {
        val m = VIDEO.find(url) ?: return listOf(url)
        val (id, live) = m.destructured
        fun of(name: String) = "https://i.ytimg.com/vi/$id/$name$live.jpg"
        val large = when {
            widthPx > 640 -> listOf(of("maxresdefault"), of("hq720"), of("sddefault"))
            widthPx > 336 -> listOf(of("hq720"), of("sddefault"))
            else -> emptyList()
        }
        return (large.filter { it !in missing } + url).distinct()
    }

    fun gone(url: String) { if (missing.size < 5_000) missing += url }
}

/**
 * Loads each video picture at the sharpest size YouTube has for the space it fills. It knows that
 * space from the image being drawn, so every list and page gets it without measuring anything twice.
 */
class SharpPosters : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed()
        val width = (chain.size.width as? Dimension.Pixels)?.px ?: Int.MAX_VALUE
        for (better in Posters.candidates(url, width).dropLast(1)) {
            val result = chain.withRequest(chain.request.newBuilder().data(better).build()).proceed()
            if (result !is ErrorResult) return result
            // Offline or a dropped connection says nothing about the picture.
            if ((result.throwable as? HttpException)?.response?.code != 404) break
            Posters.gone(better)
        }
        return chain.proceed()
    }
}

/** A video's picture, drawn with the best scaling: large tablets and 8K screens enlarge it. */
@Composable
fun Poster(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) =
    AsyncImage(model = url, contentDescription = null, contentScale = contentScale, filterQuality = FilterQuality.High, modifier = modifier)
