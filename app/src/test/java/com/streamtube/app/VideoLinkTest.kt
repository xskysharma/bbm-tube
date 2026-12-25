package com.streamtube.app

import com.streamtube.app.ui.VideoLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VideoLinkTest {
    @Test fun theMomentIsInTheLink() {
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=74", VideoLink.of("dQw4w9WgXcQ", 74_900))
        assertEquals("https://youtu.be/dQw4w9WgXcQ", VideoLink.of("dQw4w9WgXcQ", 400))
        assertEquals("https://youtu.be/dQw4w9WgXcQ", VideoLink.of("dQw4w9WgXcQ"))
    }

    @Test fun everyWayToWriteATime() {
        for ((u, s) in listOf("https://youtu.be/a?t=74" to 74L, "https://youtu.be/a?si=x&t=74s" to 74L, "https://www.youtube.com/watch?v=a&t=1m14s" to 74L, "https://www.youtube.com/watch?v=a#t=1h2m3s" to 3723L, "https://www.youtube.com/embed/a?start=90" to 90L, "https://youtu.be/a?list=t" to 0L, "https://youtu.be/a" to 0L))
            assertEquals(u, s, VideoLink.startOf(u))
        assertEquals(74L, VideoLink.startOf(VideoLink.of("dQw4w9WgXcQ", 74_000)))
    }

    @Test fun otherForms() {
        assertEquals("https://youtu.be/dQw4w9WgXcQ", VideoLink.usual("vnd.youtube:dQw4w9WgXcQ"))
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=30", VideoLink.usual("vnd.youtube:dQw4w9WgXcQ?t=30"))
        assertEquals("https://youtu.be/dQw4w9WgXcQ?t=30", VideoLink.usual("vnd.youtube://www.youtube.com/watch?v=dQw4w9WgXcQ&t=30"))
        assertEquals("cats and dogs", VideoLink.searchOf("https://www.youtube.com/results?search_query=cats+and+dogs"))
        assertNull(VideoLink.searchOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    }
}
