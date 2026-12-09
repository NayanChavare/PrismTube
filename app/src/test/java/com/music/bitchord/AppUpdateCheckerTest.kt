package com.music.bitchord.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun `stable updates beat older stable and prerelease versions`() {
        assertTrue(AppUpdateChecker.isNewer("3.5.3", "3.5.2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2", "3.5.2-beta9"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2", "3.5.2-rc1"))
        assertFalse(AppUpdateChecker.isNewer("3.5.2", "3.5.2"))
        assertFalse(AppUpdateChecker.isNewer("3.5.2-beta9", "3.5.2"))
    }

    @Test
    fun `hotfix updates both dotted and suffixed outrank base and earlier hotfixes`() {
        assertTrue(AppUpdateChecker.isNewer("3.5.2.1", "3.5.2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2-hotfix1", "3.5.2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2-hf1", "3.5.2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2-hotfix2", "3.5.2-hotfix1"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2.2", "3.5.2.1"))
        assertTrue(AppUpdateChecker.isNewer("3.5.3", "3.5.2-hotfix2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.3", "3.5.2.2"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2-hotfix1", "3.5.2-hotfix1-beta1"))
        assertFalse(AppUpdateChecker.isNewer("3.5.2", "3.5.2-hotfix1"))
        assertFalse(AppUpdateChecker.isNewer("3.5.2-hotfix1", "3.5.2-hotfix1"))
    }

    @Test
    fun `prerelease numbering compares numerically`() {
        assertTrue(AppUpdateChecker.isNewer("3.5.2-beta10", "3.5.2-beta9"))
        assertTrue(AppUpdateChecker.isNewer("3.5.2-rc1", "3.5.2-beta10"))
        assertFalse(AppUpdateChecker.isNewer("3.5.2-beta9", "3.5.2-rc1"))
    }
}
