package app.nocturne.net

import app.nocturne.data.FeedMode
import app.nocturne.data.Track
import kotlin.math.abs

object ClipMatch {
    private fun words(text: String) = Match.words(text).joinToString(" ")
    private val credits = Regex("""(?i)\s+(?:feat\.?|ft\.?|ve|and|x)\s+|,\s*|\s+&\s+""")
    private fun artist(track: Track) = words(track.artist.split(credits, 2).first())
        .removeSuffix(" topic").removeSuffix("vevo").removeSuffix(" official").trim()
    private val suffix = Regex(""" (?:official |resmi )?(?:music video|video clip|audio|video|lyrics?|klip|sozleri|mv|hd|4k)$""")
    private fun title(track: Track): String {
        val raw = words(Match.core(track.title)).removePrefix(artist(track) + " ")
        return raw.replace(suffix, "").trim().ifBlank { raw }
    }
    private fun contains(text: String, term: String) = term.isNotBlank() && " $text ".contains(" $term ")
    private fun String.hasAny(terms: List<String>) = terms.any { contains(this, it) }
    private val wrongCut = listOf("cover", "remix", "slowed", "sped up", "speed up", "live", "canli",
        "karaoke", "reaction", "nightcore", "mashup", "instrumental", "acoustic", "akustik")
    private val audioOnly = listOf("lyrics", "lyric", "sozleri", "audio", "visualizer", "sarki sozu")
    private val anime = listOf("amv", "a m v", "anime", "animemix", "animeedit", "anime music video", "amvedit")
    private val music = listOf("music video", "muzik videosu", "video klip", "klip", "mv", "m v", "videoclip", "video clip")
    private val portrait = listOf("vertical", "dikey", "portrait", "9 16", "shorts")

    fun queries(track: Track, mode: FeedMode): List<String> {
        val name = title(track)
        val by = artist(track)
        if (mode == FeedMode.Normal || name.isBlank() || by.isBlank()) return emptyList()
        return if (mode == FeedMode.Amv) listOf("$by $name AMV shorts", "$name $by anime edit")
        else listOf("$by $name official music video", "$by $name official vertical video")
    }

    fun query(track: Track, mode: FeedMode) = queries(track, mode).firstOrNull().orEmpty()
    fun best(track: Track, mode: FeedMode, results: List<Track>) = ranked(track, mode, results).firstOrNull()

    fun ranked(track: Track, mode: FeedMode, results: List<Track>): List<Track> {
        val name = title(track)
        val by = artist(track)
        val original = words(track.title)
        if (mode == FeedMode.Normal || by.isBlank() || name.isBlank()) return emptyList()
        val distinctive = name.length >= 10 && name.count { it == ' ' } >= 2
        return results.mapNotNull { candidate ->
            val text = words(candidate.title)
            val duration = candidate.duration
            if ((duration !in 20.0..960.0 && !(candidate.isShort && duration == 0.0)) || !contains(text, name)) return@mapNotNull null
            val gap = if (track.duration > 0) abs(track.duration - duration) else 0.0
            val owner = words(candidate.artist)
            val channel = artist(candidate).replace(" ", "") == by.replace(" ", "") && !owner.endsWith(" topic")
            val credited = channel || contains(text, by)
            val amv = text.hasAny(anime)
            if (amv != (mode == FeedMode.Amv)) return@mapNotNull null
            if (text.hasAny(audioOnly) || owner.endsWith(" topic")) return@mapNotNull null
            if (wrongCut.any { contains(text, it) && !contains(original, it) }) return@mapNotNull null
            val marked = text.hasAny(music) || contains(text, "video")
            val official = marked && (contains(text, "official") || contains(text, "resmi"))
            if (amv) {
                // Some editors credit only the song title. Never guess from a short generic name.
                if (!credited && !(distinctive && text.hasAny(anime) && (duration <= 90 || gap <= 20)))
                    return@mapNotNull null
                if (track.duration > 0 && duration > track.duration + 75) return@mapNotNull null
            } else {
                if (!credited || owner.endsWith(" topic") || text.hasAny(audioOnly)) return@mapNotNull null
                // Label channels may simply publish "Artist - Song". Prefer explicitly marked clips.
                val label = owner in setOf("netd muzik", "muzikplay", "poll production", "sony music turkiye", "dmc")
                if (!channel && !label) return@mapNotNull null
                if (candidate.isShort || text.hasAny(listOf("fan made", "fanmade", "edit", "reupload", "teaser",
                        "trailer", "shorts", "behind the scenes", "unofficial", "performance", "kesit"))) return@mapNotNull null
                if (!channel && !contains(text, by)) return@mapNotNull null
                if (track.duration > 0 && (duration > track.duration + 155 ||
                        (duration < track.duration - 60 && !candidate.isShort && !text.hasAny(portrait)))) return@mapNotNull null
            }
            val score = (if (credited) 90 else 0) + (if (channel) 25 else 0) +
                (if (official) 80 else if (marked) 32 else 0) + (if (amv && candidate.isShort) 65 else if (text.hasAny(portrait)) 12 else 0) -
                minOf(gap * .35, 30.0)
            candidate to score
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.id }
    }
}
