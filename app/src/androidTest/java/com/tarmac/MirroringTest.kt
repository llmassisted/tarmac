package com.tarmac

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tarmac.service.AirPlayJni
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MirroringTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun awaitCondition(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (!condition()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for $label" }
            SystemClock.sleep(50)
        }
    }

    // 640x360 AVC at 30 fps. Only the first frame has SPS/PPS and an IDR.
    private fun frames(asset: String, count: Int): List<ByteArray> {
        val bytes = instrumentation.context.assets.open(asset).use { it.readBytes() }
        val starts = (0 until bytes.size - 4).filter {
            bytes[it] == 0.toByte() && bytes[it + 1] == 0.toByte() &&
                bytes[it + 2] == 0.toByte() && bytes[it + 3] == 1.toByte() &&
                bytes[it + 4].toInt() and 31 == 9
        }
        assertEquals(count, starts.size)
        return (starts + bytes.size).zipWithNext { a, b -> bytes.copyOfRange(a, b) }
    }

    @Test fun sustainedMirrorAndQuickReconnect() {
        val longGop = frames("long-gop.h264", 2200)
        val regular = frames("mirror.h264", 30)
        val main = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            awaitCondition("receiver startup") { AirPlayJni.audioPipeline != null }
            for (clip in listOf(longGop, regular)) {
                val count = if (clip === longGop) clip.size else 150
                AirPlayJni.onSessionState(1)
                awaitCondition("mirror surface") { AirPlayJni.videoPipeline != null }
                val pipeline = checkNotNull(AirPlayJni.videoPipeline)
                val start = SystemClock.elapsedRealtimeNanos()
                var previous = 0L
                repeat(count) { frame ->
                    val pts = start + frame * 1_000_000_000L / 30
                    val wait = (pts - SystemClock.elapsedRealtimeNanos()) / 1_000_000
                    // A burst longer than the input queue must not discard the reference chain.
                    if (wait > 0 && frame !in 619..700) SystemClock.sleep(wait)
                    val data = clip[frame % clip.size]
                    AirPlayJni.onVideoData(ByteBuffer.wrap(data), data.size, false, pts)
                    if ((frame + 1) % 150 == 0) {
                        val stats = pipeline.stats()
                        Log.i("MirrorTest", "frame=${frame + 1} $stats")
                        assertTrue("No output progress: $stats", stats.totalRenderedFrames > previous)
                        assertEquals(0L, stats.totalDecoderErrors)
                        assertEquals(0L, stats.resets)
                        previous = stats.totalRenderedFrames
                    }
                }
                awaitCondition("queue drain") { pipeline.stats().totalSubmits == count.toLong() }
                val finalStats = pipeline.stats()
                Log.i("MirrorTest", "end=$finalStats")
                assertEquals(0L, finalStats.totalDroppedFrames)
                assertEquals(0L, finalStats.resets)
                assertTrue(finalStats.totalRenderedFrames >= previous)
                assertTrue(finalStats.totalRenderedFrames + finalStats.skippedRenders >= count - 30)
                AirPlayJni.onSessionState(0)
                SystemClock.sleep(500)
            }
        } finally {
            AirPlayJni.onSessionState(0)
            instrumentation.runOnMainSync { main.finish() }
        }
    }
}
