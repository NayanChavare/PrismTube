package com.music.bitchord.data.innertube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MorpheClientTypeTest {

    @Test
    fun defaultStorageClientIsTvSabr() {
        assertEquals(MorpheClientType.TV_SABR, MorpheClientType.fromStorageKey(null))
        assertEquals(MorpheClientType.TV_SABR, MorpheClientType.fromStorageKey("UNKNOWN_CLIENT"))
        assertEquals(MorpheClientType.VISIONOS_1_02, MorpheClientType.fromStorageKey("VISIONOS_1_02"))
    }

    @Test
    fun v260ClientsAndCapabilitiesMatchMorphePatches() {
        assertEquals("2.20261119.07.00", MorpheClientType.WEB.clientVersion)
        assertTrue(MorpheClientType.WEB.userAgent.contains("Edg/142.0.0.0"))
        assertTrue(MorpheClientType.ANDROID_CREATOR.canLogin)
        assertTrue(MorpheClientType.ANDROID_CREATOR.requireLogin)

        assertEquals("1.73.21", MorpheClientType.ANDROID_VR_SABR.clientVersion)
        assertTrue(MorpheClientType.ANDROID_VR_SABR.requireSABR)
        assertTrue(MorpheClientType.ANDROID_VR_SABR.supportsMultiAudioTracks)

        assertEquals("1.91.10", MorpheClientType.ANDROID_VR_EXPERIMENTAL.clientVersion)
        assertEquals("1.73.21", MorpheClientType.ANDROID_XR_SABR.clientVersion)
        assertEquals("1.91.10", MorpheClientType.ANDROID_XR_EXPERIMENTAL.clientVersion)
        assertEquals("1.06", MorpheClientType.VISIONOS_1_06_AV1.clientVersion)
        assertFalse(MorpheClientType.VISIONOS_1_02.requireJS)
        assertFalse(MorpheClientType.VISIONOS_1_02.requireSABR)
    }

    @Test
    fun signedInFallbackFollowsMorpheV290Order() {
        val visionSignedIn = MorpheClientType.fallbackOrder(
            preferred = MorpheClientType.VISIONOS_1_02,
            signedIn = true,
            tvCookieRejected = false,
        )
        assertEquals(MorpheClientType.VISIONOS_1_02, visionSignedIn[0])
        assertEquals(MorpheClientType.TV_SABR, visionSignedIn[1])
        assertEquals(MorpheClientType.TV_SABR_WII_U, visionSignedIn[2])
        assertEquals(MorpheClientType.ANDROID_CREATOR, visionSignedIn[3])
        assertFalse(MorpheClientType.VISIONOS_1_06 in visionSignedIn)
        assertFalse(MorpheClientType.VISIONOS_1_03 in visionSignedIn)
        assertFalse(MorpheClientType.VISIONOS_1_06_AV1 in visionSignedIn)

        val tvSabrSignedIn = MorpheClientType.fallbackOrder(
            preferred = MorpheClientType.TV_SABR,
            signedIn = true,
            tvCookieRejected = false,
        )
        assertEquals(MorpheClientType.TV_SABR, tvSabrSignedIn[0])
        assertEquals(MorpheClientType.TV_SABR_WII_U, tvSabrSignedIn[1])
        assertEquals(MorpheClientType.ANDROID_CREATOR, tvSabrSignedIn[2])
        assertEquals(MorpheClientType.TV_DASH, tvSabrSignedIn[3])

        val tvRejected = MorpheClientType.fallbackOrder(
            preferred = MorpheClientType.TV_SABR,
            signedIn = true,
            tvCookieRejected = true,
        )
        assertEquals(MorpheClientType.ANDROID_CREATOR, tvRejected[0])
        assertFalse(MorpheClientType.TV_SABR in tvRejected)
        assertFalse(MorpheClientType.TV_SABR_WII_U in tvRejected)
        assertFalse(MorpheClientType.TV_DASH in tvRejected)
    }
}
