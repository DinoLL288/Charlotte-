package com.charlotte.luke.nativeapp.logic

import com.charlotte.luke.nativeapp.data.BucketItem

/**
 * Port of assets/js/bucket-list.js sortBucketItems: undone items
 * first, in the order they were added; done items after, most recently
 * ticked first. Returns a new list, never mutates.
 */
fun sortBucketItems(items: List<BucketItem>): List<BucketItem> {
    val undone = items.filter { !it.done }
    val done = items.filter { it.done }
        .sortedByDescending { it.doneAt ?: it.addedAt }
    return undone + done
}
