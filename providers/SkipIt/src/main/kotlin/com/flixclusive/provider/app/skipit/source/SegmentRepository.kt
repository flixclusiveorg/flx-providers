package com.flixclusive.provider.app.skipit.source

import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.app.skipit.segment.Segment
import com.flixclusive.provider.app.skipit.segment.fitSegments
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

// Memory only: TheIntroDB's terms allow caching for the session, not on disk.
internal class SegmentRepository(private val sources: List<SegmentSource>) {
    private val cache = ConcurrentHashMap<PlaybackItem, List<Segment>>()
    private val marked = ConcurrentHashMap<PlaybackItem, List<Segment>>()

    // The user's own mark replaces whatever a service has for that type.
    fun known(item: PlaybackItem): List<Segment> {
        val own = marked[item].orEmpty()
        val others = cache[item].orEmpty().filter { segment -> own.none { it.type == segment.type } }
        return (own + others).sortedBy { it.startMs }
    }

    fun addMarked(item: PlaybackItem, segment: Segment) {
        marked[item] = marked[item].orEmpty().filter { it.type != segment.type } + segment
    }

    suspend fun load(item: PlaybackItem) {
        if (cache.containsKey(item)) return

        var failed = false
        for (source in sources) {
            val segments =
                try {
                    fitSegments(source.fetch(item), item.durationMs)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failed = true
                    warnLog("[SkipIt] ${source.javaClass.simpleName} failed: $e")
                    continue
                }

            if (segments.isNotEmpty()) {
                cache[item] = segments
                return
            }
        }

        if (!failed) cache[item] = emptyList()
    }
}
