package com.music.bitchord.data.innertube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MorpheClientTypeTest {

    @Test
    fun defaultStorageClientIsVisionOs102() {
        assertEquals(MorpheClientType.VISIONOS_1_02, MorpheClientType.fromStorageKey(null))
        assertEquals(MorpheClientType.VISIONOS_1_02, MorpheClientType.fromStorageKey("UNKNOWN_CLIENT"))
        assertEquals(MorpheClientType.TV_SABR, MorpheClientType.fromStorageKey("TV_SABR"))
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
    fun fallbackOrderStartsAtPreferredEvenWhenSignedIn() {
        val visionSignedIn = MorpheClientType.fallbackOrder(
            preferred = MorpheClientType.VISIONOS_1_02,
            signedIn = true,
            tvCookieRejected = false,
        )
        assertEquals(MorpheClientType.VISIONOS_1_02, visionSignedIn.first())
        assertTrue(
            visionSignedIn.indexOf(MorpheClientType.TV_SABR) <
                visionSignedIn.indexOf(MorpheClientType.ANDROID_CREATOR),
        )

        val tvSabrSignedIn = MorpheClientType.fallbackOrder(
            preferred = MorpheClientType.TV_SABR,
            signedIn = true,
            tvCookieRejected = false,
        )
        assertEquals(MorpheClientType.TV_SABR, tvSabrSignedIn[0])
        assertEquals(MorpheClientType.TV_SABR_WII_U, tvSabrSignedIn[1])
    }
}
