package com.tarmac.service

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionCallbacksTest {
    private val pending = mutableListOf<Runnable>()
    private val callbacks = SessionCallbacks { pending.add(it) }

    @Test
    fun `session actions run on dispatch in posting order`() {
        val events = mutableListOf<String>()
        callbacks.post { events.add("active") }
        callbacks.post { events.add("idle") }
        assertEquals(0, events.size)
        pending.forEach { it.run() }
        assertEquals(listOf("active", "idle"), events)
    }

    @Test
    fun `restart discards pending and late work from the old server only`() {
        val events = mutableListOf<String>()
        callbacks.post { events.add("old active") }
        callbacks.close()
        val next = SessionCallbacks { pending.add(it) }
        next.post { events.add("new active") }
        callbacks.post { events.add("old idle") }
        pending.forEach { it.run() }
        assertEquals(listOf("new active"), events)
    }
}
