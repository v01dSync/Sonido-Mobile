package com.sonido.mobile.data

import uniffi.sonido_core.TrackInfo
import kotlin.random.Random

enum class RepeatMode {
    OFF,
    ALL,
    ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

object PlaybackOrder {

    fun buildShuffleOrder(
        trackIds: List<String>,
        anchorId: String? = null,
        avoidFirstId: String? = null
    ): List<String> {
        if (trackIds.size <= 1) return trackIds.toList()

        if (anchorId != null && anchorId in trackIds) {
            val rest = trackIds.filter { it != anchorId }.shuffled(Random)
            return listOf(anchorId) + rest
        }

        val shuffled = trackIds.shuffled(Random).toMutableList()
        if (avoidFirstId != null && shuffled.size > 1 && shuffled[0] == avoidFirstId) {
            val swapIdx = Random.nextInt(1, shuffled.size)
            val tmp = shuffled[0]
            shuffled[0] = shuffled[swapIdx]
            shuffled[swapIdx] = tmp
        }
        return shuffled
    }

    fun syncShuffleOrder(
        currentOrder: List<String>,
        queueIds: List<String>,
        anchorId: String? = null,
        insertNextId: String? = null
    ): List<String> {
        val queueSet = queueIds.toHashSet()
        val kept = currentOrder.filter { it in queueSet }
        val keptSet = kept.toHashSet()
        val missing = queueIds.filter { it !in keptSet }.shuffled(Random)

        val result = kept.toMutableList()
        for (id in missing) {
            val anchorPos = anchorId?.let { result.indexOf(it) } ?: -1
            if (insertNextId != null && id == insertNextId) {
                val insertPos = if (anchorPos >= 0) anchorPos + 1 else 0
                result.add(insertPos.coerceIn(0, result.size), id)
                continue
            }
            val minPos = if (anchorPos >= 0) anchorPos + 1 else 0
            val pos = if (minPos <= result.size) Random.nextInt(minPos, result.size + 1) else result.size
            result.add(pos, id)
        }

        if (insertNextId != null && insertNextId in queueSet) {
            val anchorPos = anchorId?.let { result.indexOf(it) } ?: -1
            val nextPos = result.indexOf(insertNextId)
            if (anchorPos >= 0 && nextPos >= 0 && nextPos != anchorPos + 1 && insertNextId != anchorId) {
                result.removeAt(nextPos)
                val updatedAnchor = result.indexOf(anchorId)
                result.add((updatedAnchor + 1).coerceIn(0, result.size), insertNextId)
            }
        }

        return result
    }

    fun resolveOrderIndices(
        queue: List<TrackInfo>,
        shuffleEnabled: Boolean,
        shuffleOrder: List<String>
    ): List<Int> {
        if (queue.isEmpty()) return emptyList()
        if (!shuffleEnabled) return queue.indices.toList()

        val indexById = HashMap<String, Int>(queue.size)
        queue.forEachIndexed { idx, track -> indexById[track.id] = idx }

        val seen = HashSet<Int>(queue.size)
        val ordered = ArrayList<Int>(queue.size)
        for (id in shuffleOrder) {
            val idx = indexById[id]
            if (idx != null && seen.add(idx)) {
                ordered.add(idx)
            }
        }
        for (idx in queue.indices) {
            if (seen.add(idx)) ordered.add(idx)
        }
        return ordered
    }

    fun getNextTrackIndex(
        queueLength: Int,
        currentIndex: Int,
        order: List<Int>,
        repeatMode: RepeatMode,
        isAuto: Boolean,
        autoAddEnabled: Boolean = false
    ): Int? {
        if (queueLength == 0 || order.isEmpty()) return null
        if (isAuto && repeatMode == RepeatMode.ONE) {
            return if (currentIndex in 0 until queueLength) currentIndex else order[0]
        }
        val pos = order.indexOf(currentIndex)
        if (pos < 0) return order[0]
        if (pos + 1 < order.size) return order[pos + 1]
        if (repeatMode == RepeatMode.OFF && (isAuto || autoAddEnabled)) return null
        return order[0]
    }

    fun getPreviousTrackIndex(
        queueLength: Int,
        currentIndex: Int,
        order: List<Int>
    ): Int? {
        if (queueLength == 0 || order.isEmpty()) return null
        val pos = order.indexOf(currentIndex)
        if (pos <= 0) return order[0]
        return order[pos - 1]
    }
}
