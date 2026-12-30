package com.nasr.homenet

import org.junit.Assert.*
import org.junit.Test

class JarvisTest {
    @Test fun onlyTailscaleAddresses() {
        assertTrue(Jarvis.isTailscale("100.64.0.1"))
        assertTrue(Jarvis.isTailscale("100.127.255.254"))
        for (bad in listOf("", "100.63.0.1", "100.128.0.1", "192.168.1.5", "100.64.0", "100.64.0.256", "100.64.0.1.evil.com", "evil.com", "100.64.0.1:80", "fe80::1"))
            assertFalse(bad, Jarvis.isTailscale(bad))
    }

    @Test fun onlyHomeCommands() {
        assertEquals("/api/home/lamp_control/on", Jarvis.path("lamp_control", "on", emptyMap()))
        assertEquals("/api/home/tv_control/open_app?app=a%26b%3Dc+d", Jarvis.path("tv_control", "open_app", mapOf("app" to "a&b=c d")))
        assertEquals("/api/home/door_lock/status", Jarvis.path("door_lock", "status", emptyMap()))
        assertNull(Jarvis.path("door_lock", "unlock", emptyMap()))
        assertNull(Jarvis.path("door_lock", "lock", emptyMap()))
        assertNull(Jarvis.path("pc_control", "lock", emptyMap()))
        assertNull(Jarvis.path("lamp_control", "../../chat", emptyMap()))
        assertNull(Jarvis.path(null, "on", emptyMap()))
        assertNull(Jarvis.path("lamp_control", null, emptyMap()))
    }
}