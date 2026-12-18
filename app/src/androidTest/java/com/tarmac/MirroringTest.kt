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

    // One second of 640x360 AVC at 30 fps, IDR + SPS/PPS first, AUD before each frame.
    private fun frames(): List<ByteArray> {
        val bytes = instrumentation.context.assets.open("mirror.h264").use { it.readBytes() }
        val starts = (0 until bytes.size - 4).filter {
            bytes[it] == 0.toByte() && bytes[it + 1] == 0.toByte() &&
                bytes[it + 2] == 0.toByte() && bytes[it + 3] == 1.toByte() &&
                bytes[it + 4].toInt() and 31 == 9
        }
        assertEquals(30, starts.size)
        return (starts + bytes.size).zipWithNext { a, b -> bytes.copyOfRange(a, b) }
    }

    @Test fun sustainedMirrorAndQuickReconnect() {
        val clip = frames()
        val main = instrumentation.startActivitySync(
            Intent(instrumentation.targetContext, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            awaitCondition("receiver startup") { AirPlayJni.audioPipeline != null }
            for (seconds in listOf(65, 5)) {
                AirPlayJni.onSessionState(1)
                awaitCondition("mirror surface") { AirPlayJni.videoPipeline != null }
                val pipeline = checkNotNull(AirPlayJni.videoPipeline)
                val start = SystemClock.elapsedRealtimeNanos()
                var previous = 0L
                repeat(seconds * 30) { frame ->
                    val pts = start + frame * 1_000_000_000L / 30
                    val wait = (pts - SystemClock.elapsedRealtimeNanos()) / 1_000_000
                    if (wait > 0) SystemClock.sleep(wait)
                    val data = clip[frame % 30]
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
                AirPlayJni.onSessionState(0)
                SystemClock.sleep(500)
            }
        } finally {
            AirPlayJni.onSessionState(0)
            instrumentation.runOnMainSync { main.finish() }
        }
    }
}
