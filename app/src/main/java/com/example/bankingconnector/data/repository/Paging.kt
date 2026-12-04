package com.example.bankingconnector.data.repository

/** The rows of a list that grows as the user scrolls: what is loaded so far, and whether more is stored. */
data class Page<T>(val items: List<T>, val hasMore: Boolean)

/** Rows loaded at once, and added each time the user scrolls near the end of a list. */
const val PAGE_SIZE = 30

/**
 * The limit that loads the row at zero-based [rank] too. Returns [current] when it is already loaded, otherwise
 * the smallest whole number of pages that reaches it.
 */
fun limitToReach(rank: Int, current: Int): Int =
    if (rank < current) current else (rank / PAGE_SIZE + 1) * PAGE_SIZE
