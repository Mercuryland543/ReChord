package com.music.bitchord.data.settings

/**
 * Stable persisted ordering for a Library "Show all" grid (Playlists, Albums,
 * Artists, Subscriptions, Podcasts, On device). Options shown in the menu are
 * filtered dynamically to the metadata present on that shelf's items.
 */
enum class LibrarySort {
    /** Whatever order the shelf itself arrived in — YouTube Music's own. */
    DEFAULT,
    TITLE_ASC,
    TITLE_DESC,
    ARTIST_ASC,
    ARTIST_DESC,
    YEAR_DESC,
    YEAR_ASC,
    TRACK_COUNT_DESC,
    TRACK_COUNT_ASC,
}

/**
 * Display mode for music lists: compact rows, large ones with every detail, a
 * grid of as many cards as fit, or a grid of a set number across. Saved by name.
 */
enum class LibraryViewType(
    /** How many across; null fits as many as the width allows. */
    val columns: Int?,
) {
    LIST(1),
    LIST_LARGE(1),
    GRID(null),
    GRID_2(2),
    GRID_3(3),
    GRID_4(4),
    GRID_5(5),
    GRID_6(6),
}
