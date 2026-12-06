package com.music.bitchord.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class InnertubeLiveParserTest {

    @Test
    fun extractWebDurationOrLive_detectsLiveAcrossOverlayBadgeViewModelAndWatchingCount() {
        val overlayLive = Json.parseToJsonElement(
            """
            {
              "videoId": "Nq2wYlWFucg",
              "thumbnailOverlays": [
                { "thumbnailOverlayTimeStatusRenderer": { "style": "LIVE", "text": { "simpleText": "LIVE" } } }
              ]
            }
            """.trimIndent(),
        ).jsonObject
        assertEquals("Live", InnertubeParser.extractWebDurationOrLive(overlayLive))

        val lockupBadgeLive = Json.parseToJsonElement(
            """
            {
              "contentId": "MImu1PS0cB0",
              "contentImage": {
                "thumbnailViewModel": {
                  "overlays": [
                    {
                      "thumbnailOverlayBadgeViewModel": {
                        "thumbnailBadges": [
                          { "thumbnailBadgeViewModel": { "badgeStyle": "THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE" } }
                        ]
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject
        assertEquals("Live", InnertubeParser.extractWebDurationOrLive(lockupBadgeLive))

        val badgeLiveNow = Json.parseToJsonElement(
            """
            {
              "badges": [
                { "metadataBadgeRenderer": { "style": "BADGE_STYLE_TYPE_LIVE_NOW", "label": "LIVE" } }
              ]
            }
            """.trimIndent(),
        ).jsonObject
        assertEquals("Live", InnertubeParser.extractWebDurationOrLive(badgeLiveNow))

        val watchingFallback = Json.parseToJsonElement("""{ "videoId": "abc12345678" }""").jsonObject
        assertEquals(
            "Live",
            InnertubeParser.extractWebDurationOrLive(watchingFallback, "Aaj Tak • 8.3K watching"),
        )

        val vodLength = Json.parseToJsonElement(
            """{ "lengthText": { "simpleText": "29:50" } }""",
        ).jsonObject
        assertEquals("29:50", InnertubeParser.extractWebDurationOrLive(vodLength, "Streamed 2d ago"))
    }
}
