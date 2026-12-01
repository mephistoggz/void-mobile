package app.nocturne.ui

/**
 * Finds the colour a cover is "about": the most present vivid hue, not the average, which is
 * usually a muddy brown. Works on plain ARGB pixels so it can be checked without a phone.
 */
object CoverTone {
    private const val BINS = 36

    /** The cover's characteristic colour as opaque ARGB, or null when the cover is black, white or grey. */
    fun of(pixels: IntArray): Int? {
        val weight = FloatArray(BINS)
        val red = FloatArray(BINS)
        val green = FloatArray(BINS)
        val blue = FloatArray(BINS)
        var seen = 0
        var vivid = 0
        for (p in pixels) {
            if (p ushr 24 < 128) continue
            seen++
            val r = (p shr 16 and 0xFF) / 255f
            val g = (p shr 8 and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            val max = maxOf(r, g, b)
            val min = minOf(r, g, b)
            val spread = max - min
            val saturation = if (max <= 0f) 0f else spread / max
            // Shadows, highlights and greys say nothing about the cover's colour.
            if (max < 0.16f || saturation < 0.2f) continue
            vivid++
            val hue = when (max) {
                r -> ((g - b) / spread + 6f) % 6f
                g -> (b - r) / spread + 2f
                else -> (r - g) / spread + 4f
            } * 60f
            val bin = (hue / 360f * BINS).toInt().coerceIn(0, BINS - 1)
            val w = saturation * saturation * max
            weight[bin] += w
            red[bin] += r * w
            green[bin] += g * w
            blue[bin] += b * w
        }
        if (seen == 0 || vivid < seen * 0.03f) return null
        var best = 0
        var bestScore = -1f
        for (i in 0 until BINS) {
            val score = weight[i] + 0.5f * (weight[(i + 1) % BINS] + weight[(i + BINS - 1) % BINS])
            if (score > bestScore) {
                bestScore = score
                best = i
            }
        }
        var w = 0f
        var r = 0f
        var g = 0f
        var b = 0f
        for (i in intArrayOf((best + BINS - 1) % BINS, best, (best + 1) % BINS)) {
            w += weight[i]
            r += red[i]
            g += green[i]
            b += blue[i]
        }
        if (w <= 0f) return null
        fun channel(v: Float) = (v / w * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
}
