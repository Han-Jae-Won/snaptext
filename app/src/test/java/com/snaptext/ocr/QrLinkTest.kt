package com.snaptext.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrLinkTest {
    @Test
    fun showsTheWholeHost() {
        assertEquals("naver.com.login-check.example", qrLinkHost("https://naver.com.login-check.example/path?a=1"))
        assertEquals("example.com", qrLinkHost("HTTP://Example.com"))
    }

    @Test
    fun onlyHttpLinksOpen() {
        assertNull(qrLinkHost("javascript:alert(1)"))
        assertNull(qrLinkHost("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(qrLinkHost("file:///sdcard/x"))
        assertNull(qrLinkHost("just some text"))
        assertNull(qrLinkHost("https://"))
    }

    @Test
    fun warnsAboutLookalikesAndHttp() {
        assertNotNull(qrLinkWarning("https://xn--80ak6aa92e.com/"))
        assertNotNull(qrLinkWarning("http://example.com"))
        assertNull(qrLinkWarning("https://example.com"))
    }
}
