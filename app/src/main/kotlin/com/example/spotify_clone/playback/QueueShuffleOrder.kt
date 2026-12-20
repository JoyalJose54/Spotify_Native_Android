package com.example.spotify_clone.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * A fixed shuffled order. Unlike ExoPlayer's own, a song added to the queue plays right after the song
 * it was added behind, instead of at a random place.
 */
@OptIn(UnstableApi::class)
class QueueShuffleOrder(private val order: IntArray) : ShuffleOrder {
    private val positions = IntArray(order.size).also { order.forEachIndexed { position, index -> it[index] = position } }

    override fun getLength() = order.size

    override fun getNextIndex(index: Int) = order.getOrElse(positions[index] + 1) { C.INDEX_UNSET }

    override fun getPreviousIndex(index: Int) = order.getOrElse(positions[index] - 1) { C.INDEX_UNSET }

    override fun getFirstIndex() = order.firstOrNull() ?: C.INDEX_UNSET

    override fun getLastIndex() = order.lastOrNull() ?: C.INDEX_UNSET

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        val shifted = order.map { if (it >= insertionIndex) it + insertionCount else it }
        val after = if (insertionIndex == 0) 0 else shifted.indexOf(insertionIndex - 1) + 1
        val added = insertionIndex until insertionIndex + insertionCount
        return QueueShuffleOrder((shifted.take(after) + added + shifted.drop(after)).toIntArray())
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        return QueueShuffleOrder(
            order.filter { it < indexFrom || it >= indexToExclusive }
                .map { if (it >= indexToExclusive) it - count else it }
                .toIntArray()
        )
    }

    override fun cloneAndClear(): ShuffleOrder = QueueShuffleOrder(IntArray(0))
}
