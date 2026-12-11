package dev.netmtr.app.probe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostsTest {
    @Test
    fun acceptsIpAndDomains() {
        assertEquals("8.8.8.8", Hosts.normalize(" 8.8.8.8 "))
        assertEquals("dns.google", Hosts.normalize("DNS.Google."))
        assertEquals("2001:4860:4860::8888", Hosts.normalize("[2001:4860:4860::8888]"))
    }

    @Test
    fun rejectsPingOptions() {
        assertNull(Hosts.normalize("-c5"))
        assertNull(Hosts.normalize("-s65000"))
        assertNull(Hosts.normalize("bad host"))
        assertNull(Hosts.normalize("a..b"))
        assertNull(Hosts.normalize("::1::2"))
    }

    @Test
    fun cyrillicDomainBecomesPunycode() {
        val host = Hosts.normalize("пример.рф")
        assertTrue(host!!.startsWith("xn--"))
    }

    @Test
    fun linkLocalIsPrivate() {
        assertTrue(Hosts.isPrivate("169.254.1.1"))
    }
}
