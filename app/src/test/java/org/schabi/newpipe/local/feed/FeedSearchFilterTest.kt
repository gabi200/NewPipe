package org.schabi.newpipe.local.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.item.StreamItem

class FeedSearchFilterTest {
    private val sampleItems = listOf(
        createStreamItem(1L, "Rust Ownership Deep Dive", "Tech Explained"),
        createStreamItem(2L, "Building an Android App in Kotlin", "Mobile Dev"),
        createStreamItem(3L, "GPU Benchmark Review", "Linus Tech Tips")
    )

    @Test
    fun `blank query returns original list`() {
        assertSame(sampleItems, FeedFragment.filterFeedItems(sampleItems, ""))
        assertSame(sampleItems, FeedFragment.filterFeedItems(sampleItems, "   "))
    }

    @Test
    fun `matches video title case insensitively`() {
        val result = FeedFragment.filterFeedItems(sampleItems, "kotlin")
        assertEquals(listOf(sampleItems[1]), result)
    }

    @Test
    fun `matches uploader name case insensitively`() {
        val result = FeedFragment.filterFeedItems(sampleItems, "linus")
        assertEquals(listOf(sampleItems[2]), result)
    }

    @Test
    fun `matches multiple terms across title and uploader`() {
        val result = FeedFragment.filterFeedItems(sampleItems, "tech gpu")
        assertEquals(listOf(sampleItems[2]), result)
    }

    @Test
    fun `returns empty list when nothing matches`() {
        val result = FeedFragment.filterFeedItems(sampleItems, "nonexistent")
        assertTrue(result.isEmpty())
    }

    private fun createStreamItem(uid: Long, title: String, uploader: String): StreamItem {
        val entity = StreamEntity(
            uid = uid,
            serviceId = 0,
            url = "https://example.com/watch?v=$uid",
            title = title,
            streamType = StreamType.VIDEO_STREAM,
            duration = 120L,
            uploader = uploader
        )
        return StreamItem(StreamWithState(entity, null))
    }
}
