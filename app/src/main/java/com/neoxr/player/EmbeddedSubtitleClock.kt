package com.neoxr.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextRenderer
import java.util.TreeMap

/**
 * Media3 only publishes a CueGroup after its text renderer reaches that cue.
 * A text-only player can seek ahead of or behind the main player and decode both
 * text and bitmap tracks. Cue timestamps are compared against the main player's
 * shifted position, so the subtitle output does not inherit the second clock's drift.
 */
@UnstableApi
internal class EmbeddedSubtitleClock(
    context: Context,
    source: DataSource.Factory,
    item: MediaItem,
    selection: TrackSelectionOverride,
    startMs: Long,
    private val onError: () -> Unit
) {
    private companion object {
        const val PREROLL_MS = 12_000L
        const val LEAD_MS = 200L
    }

    private val groups = TreeMap<Long, List<Cue>>()
    private var waitingForSeek = false
    private var decodedFromMs = preroll(startMs)
    private val period = Timeline.Period()
    private val player = ExoPlayer.Builder(context, RenderersFactory { handler, _, _, text, _ ->
        arrayOf<Renderer>(TextRenderer(text, handler.looper))
    }).setMediaSourceFactory(DefaultMediaSourceFactory(source))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 5_000, 100, 250)
            .setTargetBufferBytes(4 * 1024 * 1024).build())
        .build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setOverrideForType(selection).build()
            addListener(object : Player.Listener {
                override fun onCues(cueGroup: CueGroup) {
                    if (waitingForSeek || cueGroup.presentationTimeUs == C.TIME_UNSET) return
                    val periodIndex = currentPeriodIndex
                    if (periodIndex < currentTimeline.periodCount) {
                        currentTimeline.getPeriod(periodIndex, period)
                        groups[cueGroup.presentationTimeUs + period.positionInWindowUs] = cueGroup.cues
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) waitingForSeek = false
                }

                override fun onPlayerError(error: PlaybackException) {
                    onError()
                }
            })
            setMediaItem(item, decodedFromMs)
            prepare()
        }

    fun seek(positionMs: Long) {
        if (!player.currentTimeline.isEmpty && !player.isCurrentMediaItemSeekable) return
        val target = positionMs.coerceAtLeast(0)
        if (target >= decodedFromMs && target <= player.currentPosition + LEAD_MS &&
            player.playbackState != Player.STATE_IDLE) return
        decodedFromMs = preroll(target)
        groups.clear()
        waitingForSeek = true
        player.seekTo(decodedFromMs)
    }

    fun render(positionMs: Long?, playing: Boolean, speed: Float): List<Cue> {
        if (positionMs == null || player.playerError != null) {
            player.pause()
            return emptyList()
        }
        val leadMs = player.currentPosition - positionMs
        if (positionMs < decodedFromMs || leadMs < -PREROLL_MS - 1_000) seek(positionMs)
        if (!playing && leadMs >= LEAD_MS) {
            player.pause()
        } else {
            // Seek before the target so a subtitle already visible there is decoded.
            // Legacy TextRenderer only advances while started, including when the
            // main player is paused. The text clock stops after decoding the target.
            val desiredSpeed = if (leadMs < -400) 12f else
                (speed * (1f + (LEAD_MS - leadMs) / 1_000f).coerceIn(0.1f, 1.5f) * 20)
                    .toInt().coerceAtLeast(1) / 20f
            if (player.playbackParameters.speed != desiredSpeed) player.setPlaybackSpeed(desiredSpeed)
            player.play()
        }
        val keepFrom = maxOf(decodedFromMs, positionMs - PREROLL_MS)
        val lastBefore = groups.floorKey(keepFrom * 1_000)
        if (lastBefore != null) groups.headMap(lastBefore, false).clear()
        decodedFromMs = keepFrom
        val entry = groups.floorEntry(positionMs * 1_000) ?: return emptyList()
        return entry.value
    }

    private fun preroll(positionMs: Long) = (positionMs - PREROLL_MS).coerceAtLeast(0)

    fun pause() = player.pause()
    fun release() = player.release()
}
