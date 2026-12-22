package app.nocturne.data

import java.text.Normalizer
import java.util.Locale

enum class FeedMode { Normal, Clip, Amv }

data class Pick(val track: Track, val because: String)

/** Local ranking and exclusion shared by Home and the vertical preview feed. */
object Discovery {
    private val label = Regex("""(?i)[\[(]?\s*(?:(?:official|resmi)\s+)?(?:music video|video clip|audio|video|lyrics?|lyric video|visualizer|klip|sözleri|hd|4k)\s*[\])]?\s*$""")
    private val nonWord = Regex("""[^\p{L}\p{N}]""")
    private fun clean(s: String) = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        .replace('ı', 'i').replace(nonWord, "")
    private fun artist(s: String) = clean(s.lowercase(Locale.ROOT).removeSuffix(" - topic").removeSuffix("vevo"))
    fun songKey(title: String, by: String): String {
        val owner = artist(by)
        var name = title.trim()
        repeat(3) { name = name.replace(label, "").trim() }
        val key = clean(name).ifEmpty { clean(title) }
        return owner + "/" + if (key.length > owner.length) key.removePrefix(owner) else key
    }

    /** Interleave recent local plays, the linked account and repeat listens. Diversify artists first. */
    fun seeds(d: LibraryData, stats: StatsData, remote: List<Track>): List<Track> {
        val plays = mutableMapOf<String, Int>()
        stats.days.values.forEach { day ->
            day.plays.forEach { (id, count) -> plays[id] = (plays[id] ?: 0) + count }
        }
        val top = plays.keys.sortedByDescending { plays[it] }.mapNotNull { id ->
            d.tracks[id] ?: stats.songs[id]?.let { Track(id, it.title, it.artist, cover = it.cover) }
        }
        val sources = listOf(d.resolve(d.interests.filterValues { it }.keys.toList().asReversed()), d.resolve(d.history), remote, top)
        val all = buildList {
            for (i in 0 until sources.maxOf { it.size }) for (source in sources) source.getOrNull(i)?.let { add(it) }
        }.distinctBy { it.id }.filter { d.interests[it.id] != false }
        val unique = all.distinctBy { artist(it.artist) }.sortedByDescending { d.artistFeedback[artist(it.artist)] ?: 0 }
        return (unique + all).distinctBy { it.id }.take(60)
    }

    fun mix(
        d: LibraryData, stats: StatsData, remote: List<Track>,
        radios: List<Pair<Track, List<Track>>>, queued: List<Track> = emptyList(),
    ): List<Pick> {
        val ids = (d.history + d.favorites + d.previewIds + d.interests.keys + stats.songs.keys).toHashSet()
        val keys = d.previewKeys.toHashSet()
        stats.songs.values.forEach { keys += songKey(it.title, it.artist) }
        for (song in d.resolve(d.history + d.favorites + d.interests.keys) + remote + queued + radios.map { it.first }) {
            ids += song.id
            keys += songKey(song.title, song.artist)
        }
        val picks = mutableListOf<Pick>()
        for (i in 0 until (radios.maxOfOrNull { it.second.size } ?: 0)) {
            for ((seed, tracks) in radios) {
                val song = tracks.getOrNull(i) ?: continue
                if (song.video == null || song.title.isBlank() || song.id in ids) continue
                if (song.duration > 0 && song.duration !in 20.0..900.0) continue
                if (!keys.add(songKey(song.title, song.artist))) continue
                ids += song.id
                picks += Pick(song, seed.artist.ifBlank { seed.title })
            }
        }
        return picks.sortedByDescending {
            (d.artistFeedback[artist(it.track.artist)] ?: 0) * 2 + (d.artistFeedback[artist(it.because)] ?: 0)
        }
    }

    fun rate(d: LibraryData, track: Track, like: Boolean): LibraryData {
        val previous = d.interests[track.id]
        if (previous == like) return d
        val votes = LinkedHashMap(d.interests)
        votes.remove(track.id)
        votes[track.id] = like
        while (votes.size > 1000) votes.remove(votes.keys.first())
        val key = artist(track.artist)
        val delta = (if (like) 1 else -1) * (if (previous == null) 3 else 6)
        val score = ((d.artistFeedback[key] ?: 0) + delta).coerceIn(-5,5)
        return d.copy(interests = votes, artistFeedback = if (key.isBlank()) d.artistFeedback else
            (d.artistFeedback + (key to score)).entries.toList().takeLast(200).associate { it.toPair() })
    }

    /** Only real playback time affects ranking. Retain the last 200 artist signals. */
    fun feedback(d: LibraryData, pick: Pick, playedMs: Long): LibraryData {
        if (pick.track.id in d.interests) return d
        val delta = when (playedMs) {
            in 1..2999 -> -1
            in 18000..Long.MAX_VALUE -> 1
            else -> return d
        }
        val scores = LinkedHashMap(d.artistFeedback)
        for (key in setOf(artist(pick.track.artist), artist(pick.because))) {
            if (key.isBlank()) continue
            val score = ((scores.remove(key) ?: 0) + delta).coerceIn(-5, 5)
            if (score != 0) scores[key] = score
        }
        while (scores.size > 200) scores.remove(scores.keys.first())
        return d.copy(artistFeedback = scores)
    }
}
