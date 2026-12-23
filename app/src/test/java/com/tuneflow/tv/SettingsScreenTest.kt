package com.tuneflow.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsScreenTest {
    @Test
    fun serverHostShowsHostAndPort() {
        assertEquals("music.example.com:4533", safeServerHost("https://music.example.com:4533/rest"))
    }

    @Test
    fun serverHostStripsCredentialsAndPath() {
        assertEquals("music.example.com", safeServerHost("https://user:secret@music.example.com/rest/token=abc"))
    }

    @Test
    fun serverHostHandlesBlankInput() {
        assertEquals("", safeServerHost(null))
        assertEquals("", safeServerHost("   "))
    }

    @Test
    fun serverHostAcceptsUnderscores() {
        assertEquals("my_navidrome:4533", safeServerHost("http://my_navidrome:4533/rest"))
    }

    @Test
    fun serverHostAcceptsSchemeLessValues() {
        assertEquals("music.example.com:4533", safeServerHost("music.example.com:4533"))
    }
}
