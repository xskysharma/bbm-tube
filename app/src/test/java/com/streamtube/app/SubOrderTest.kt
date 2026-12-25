package com.streamtube.app

import com.streamtube.app.data.SubOrder
import com.streamtube.app.data.db.Subscription
import org.junit.Assert.assertEquals
import org.junit.Test

class SubOrderTest {
    private val names = listOf("zebra", "Éclair", "eagle", "10 News", "Ábaco", "🎬 Movies", "Mango", "अरिजीत")
    private val channels = names.mapIndexed { i, n -> Subscription("u$i", "c$i", n, null, subscribedAt = i.toLong()) }

    @Test fun byNameWhateverTheCaseOrAccent() {
        assertEquals(listOf("Ábaco", "eagle", "Éclair", "Mango", "🎬 Movies", "zebra", "अरिजीत", "10 News"), SubOrder.Name.sort(channels).map { it.name })
        assertEquals(SubOrder.Name.sort(channels).reversed(), SubOrder.NameBack.sort(channels))
    }

    @Test fun byTime() {
        assertEquals("अरिजीत", SubOrder.Added.sort(channels).first().name)
        assertEquals("zebra", SubOrder.Oldest.sort(channels).first().name)
        // Without a video a channel comes after those with one, by name.
        assertEquals(listOf("Mango", "zebra", "Ábaco"), SubOrder.Latest.sort(channels, mapOf("u0" to 5L, "u6" to 9L)).take(3).map { it.name })
    }

    @Test fun letters() = assertEquals(listOf("Z", "E", "E", "#", "A", "M", "M", "अ"), names.map(SubOrder::letter))

    @Test fun anUnknownKeyIsByName() = assertEquals(SubOrder.Name, SubOrder.of("?"))
}
