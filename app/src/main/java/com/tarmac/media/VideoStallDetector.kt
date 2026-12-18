package com.tarmac.media

/** Called under codecLock. A quiet desktop is not evidence of a stuck decoder. */
internal class VideoStallDetector {
    private var lastInputMs = 0L
    private var waitingSinceMs = 0L
    private var framesWaiting = 0

    fun output() {
        framesWaiting = 0
    }

    fun input(nowMs: Long): Boolean {
        if (framesWaiting == 0 || nowMs - lastInputMs >= 1_000L) {
            waitingSinceMs = nowMs
            framesWaiting = 0
        }
        lastInputMs = nowMs
        framesWaiting++
        return framesWaiting >= 30 && nowMs - waitingSinceMs >= 3_000L
    }
}
