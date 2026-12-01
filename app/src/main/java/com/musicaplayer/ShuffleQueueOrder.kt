package com.musicaplayer

import kotlin.random.Random

internal object ShuffleQueueOrder {
    fun randomStartIndex(itemCount: Int, random: Random = Random.Default): Int? =
        if (itemCount <= 0) null else random.nextInt(itemCount)
}
