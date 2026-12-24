package com.snaptext

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test
    fun aPrivatePhotoIsNeverSentOnItsOwn() {
        for (mode in OutputMode.entries) {
            assertEquals(OutputMode.RESULT, Settings(output = mode, privateMode = true).outputNow)
            assertEquals(mode, Settings(output = mode).outputNow)
        }
    }
}
