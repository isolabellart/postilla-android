package com.darkwisp.app.repo

import com.darkwisp.app.relay.boundedMetadata
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class PreviewSecurityTest {
    private val url = "https://github.com/isolabellart/Postilla/releases/download/v2.0.28/Postilla-v2.0.28.apk"

    @Test fun permitsCanonicalReleaseAfterRename() {
        assertTrue(officialApkUrl(url, "2.0.28"))
        assertTrue(officialApkUrl(url.substringBeforeLast("/") + "/app-release.apk", "2.0.28"))
    }

    @Test fun bindsRepositoryVersionAndFileName() {
        assertFalse(officialApkUrl(url.replace("Postilla/", "postilla-android/"), "2.0.28"))
        assertFalse(officialApkUrl(url, "2.0.29"))
        assertFalse(officialApkUrl(url, "2.0.28", "app-release.apk"))
        assertFalse(officialApkUrl(url + "?query", "2.0.28"))
        assertFalse(officialApkUrl(url.replace("https:", "http:"), "2.0.28"))
    }

    @Test fun boundedMetadataCountsUtf8Bytes() {
        assertEquals("arte", "arte".toResponseBody().boundedMetadata(4))
        assertThrows(java.io.IOException::class.java) { "caffè".toResponseBody().boundedMetadata(5) }
    }
}
