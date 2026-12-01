package com.darkwisp.app.repo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostillaUpdateVersionTest {
    @Test fun newerPatchVersionIsDetected() {
        assertTrue(isNewerVersion("1.0.47", "1.0.46"))
    }

    @Test fun newerMinorAndMajorVersionsAreDetected() {
        assertTrue(isNewerVersion("1.1.0", "1.0.99"))
        assertTrue(isNewerVersion("2.0.0", "1.99.99"))
    }

    @Test fun sameOrOlderVersionsAreIgnored() {
        assertFalse(isNewerVersion("1.0.46", "1.0.46"))
        assertFalse(isNewerVersion("1.0.45", "1.0.46"))
    }

    @Test fun malformedAndPrereleaseVersionsAreRejected() {
        assertFalse(isNewerVersion("v1.0", "1.0.46"))
        assertFalse(isNewerVersion("1.0.47-beta", "1.0.46"))
        assertFalse(isNewerVersion("latest", "1.0.46"))
    }

    @Test fun canonicalVersionedReleaseAssetIsAccepted() {
        assertTrue(isPostillaReleaseApkAsset("Postilla-v1.0.63.apk", "", "1.0.63"))
        assertTrue(isPostillaReleaseApkAsset("Postilla-v1.0.88.apk", "", "1.0.88"))
    }

    @Test fun foregroundCheckBypassesThePrevious24HourCheckWindow() {
        val now = 2_000_000L
        val checkedOneMinuteAgo = now - 60_000L
        assertTrue(
            shouldPerformReleaseCheck(
                forceCheck = true,
                lastCheck = checkedOneMinuteAgo,
                now = now,
                checkIntervalMs = 24L * 60L * 60L * 1000L,
            )
        )
    }

    @Test fun overlappingForegroundChecksReuseTheCompletedResult() {
        assertTrue(shouldReuseCompletedForegroundCheck(
            lastCompletedAtElapsed = 2_500L,
            requestStartedAtElapsed = 2_000L,
        ))
        assertFalse(shouldReuseCompletedForegroundCheck(
            lastCompletedAtElapsed = 2_500L,
            requestStartedAtElapsed = 2_501L,
        ))
    }

    @Test fun backgroundCheckStillRespectsTheConfiguredInterval() {
        val now = 2_000_000L
        val interval = 24L * 60L * 60L * 1000L
        assertFalse(
            shouldPerformReleaseCheck(
                forceCheck = false,
                lastCheck = now - 60_000L,
                now = now,
                checkIntervalMs = interval,
            )
        )
        assertTrue(
            shouldPerformReleaseCheck(
                forceCheck = false,
                lastCheck = now - interval - 1L,
                now = now,
                checkIntervalMs = interval,
            )
        )
    }

    @Test fun legacyReleaseAssetIsAccepted() {
        assertTrue(isPostillaReleaseApkAsset("app-release.apk", "", "1.0.63"))
        assertTrue(isPostillaReleaseApkAsset("app-release.apk", "Postilla-v1.0.63.apk", "1.0.63"))
    }

    @Test fun unrelatedOrMismatchedAssetsAreRejected() {
        assertFalse(isPostillaReleaseApkAsset("Postilla-v1.0.62.apk", "", "1.0.63"))
        assertFalse(isPostillaReleaseApkAsset("other-app.apk", "other-app.apk", "1.0.63"))
        assertFalse(isPostillaReleaseApkAsset("app-release.apk", "Postilla-v1.0.62.apk", "1.0.63"))
    }

    @Test fun releaseNotesAreTrimmedAndBounded() {
        assertTrue(normalizePostillaReleaseNotes("  Concord improvements  ") == "Concord improvements")
        assertTrue(normalizePostillaReleaseNotes("x".repeat(12_500)).length == 12_000)
    }
}
