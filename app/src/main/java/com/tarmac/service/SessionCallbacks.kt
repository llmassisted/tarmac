package com.tarmac.service

/**
 * One queue per server lifetime. Native threads only enqueue work. Closing
 * waits for an in-flight UI action and makes queued actions harmless.
 */
internal class SessionCallbacks(private val enqueue: (Runnable) -> Unit) {
    private var closed = false

    fun post(action: () -> Unit) {
        enqueue(Runnable {
            synchronized(this) {
                if (!closed) action()
            }
        })
    }

    @Synchronized
    fun close() {
        closed = true
    }
}
