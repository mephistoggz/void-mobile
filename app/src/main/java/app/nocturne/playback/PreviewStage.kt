package app.nocturne.playback

internal enum class PreviewStage(val timeoutMs: Long) {
    Audio(5600), Refresh(4500), Segmented(4500), Failed(0);

    fun next() = when (this) {
        Audio -> Refresh
        Refresh -> Segmented
        Segmented, Failed -> Failed
    }
}
