package com.ihe1b.downloader

/** Small local lists (download history, favourites) kept as plain text in SharedPreferences. */

/** A finished download. [source] = the link it came from (empty for files saved by versions before 1.8.0). */
data class SavedItem(val name: String, val uri: String, val mime: String, val time: Long, val source: String = "")
data class FavItem(val url: String, val title: String)

private const val SEP = '\u001F'

private fun clean(s: String) = s.replace(SEP, ' ').replace('\n', ' ')

fun encodeSaved(items: List<SavedItem>): String =
    items.joinToString("\n") { listOf(clean(it.name), clean(it.uri), clean(it.mime), it.time.toString(), clean(it.source)).joinToString(SEP.toString()) }

fun decodeSaved(text: String?): List<SavedItem> =
    text.orEmpty().lines().mapNotNull { line ->
        val p = line.split(SEP)
        if (p.size == 4 || p.size == 5) SavedItem(p[0], p[1], p[2], p[3].toLongOrNull() ?: 0L, p.getOrNull(4).orEmpty()) else null
    }.distinctBy { it.uri }

fun encodeFavs(items: List<FavItem>): String =
    items.joinToString("\n") { clean(it.url) + SEP + clean(it.title) }

fun decodeFavs(text: String?): List<FavItem> =
    text.orEmpty().lines().mapNotNull { line ->
        val p = line.split(SEP)
        if (p.size == 2 && p[0].isNotBlank()) FavItem(p[0], p[1]) else null
    }.distinctBy { it.url }

fun formatDuration(seconds: Int): String =
    if (seconds <= 0) "" else if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
