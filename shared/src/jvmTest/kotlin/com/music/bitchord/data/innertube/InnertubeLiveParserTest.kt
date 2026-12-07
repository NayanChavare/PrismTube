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

    @Test
    fun `parseWebPlaylistSongs preserves setVideoId for Watch Later removal`() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "playlistVideoRenderer": {
                  "videoId": "hSMsjX3wEc4",
                  "setVideoId": "SET123456789",
                  "title": { "runs": [ { "text": "Test Video" } ] },
                  "shortBylineText": { "runs": [ { "text": "Test Channel" } ] },
                  "lengthText": { "simpleText": "10:15" }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject
        val songs = InnertubeParser.parseWebPlaylistSongs(response)
        assertEquals(1, songs.size)
        assertEquals("hSMsjX3wEc4", songs[0].videoId)
        assertEquals("SET123456789", songs[0].setVideoId)
        assertEquals("10:15", songs[0].durationText)
    }

    @Test
    fun `LikeCountFormatter increments numbers under 1000 cleanly`() {
        assertEquals("23", com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel("22", null, baseLiked = false, isLiked = true))
        assertEquals("989", com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel("988", null, baseLiked = false, isLiked = true))
        assertEquals("22", com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel("23", null, baseLiked = true, isLiked = false))
        assertEquals("1", com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel("Like", null, baseLiked = false, isLiked = true))
        assertEquals("Like", com.music.bitchord.data.model.LikeCountFormatter.adjustedLabel("1", null, baseLiked = true, isLiked = false))
    }

    @Test
    fun `parseReelItemWatch extracts sub-1k like count from accessibility or factoid when title is Like`() {
        val response = Json.parseToJsonElement(
            """
            {
              "overlay": {
                "reelPlayerOverlayRenderer": {
                  "playerOverlay": {
                    "reelPlayerOverlayViewModel": {
                      "actionBar": {
                        "reelActionBarViewModel": {
                          "buttonViewModels": [
                            {
                              "likeButtonViewModel": {
                                "toggleButtonViewModel": {
                                  "toggleButtonViewModel": {
                                    "defaultButtonViewModel": {
                                      "buttonViewModel": {
                                        "title": "Like",
                                        "accessibilityText": "like this video along with 42 other people"
                                      }
                                    },
                                    "toggledButtonViewModel": {
                                      "buttonViewModel": {
                                        "title": "43",
                                        "accessibilityText": "43 likes"
                                      }
                                    }
                                  }
                                }
                              }
                            }
                          ]
                        }
                      }
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject
        val short = InnertubeParser.parseReelItemWatch(InnertubeParser.ReelSequenceEntry("abc12345678"), response)
        assertEquals("42", short.likeCountText)
        assertEquals("43", short.likedCountText)
    }

    @Test
    fun `parseWebWatchInfo parses collaborator channels and description redirect links`() {
        val response = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "results": {
                    "results": {
                      "contents": [
                        {
                          "videoSecondaryInfoRenderer": {
                            "owner": {
                              "videoOwnerRenderer": {
                                "attributedTitle": { "content": "Sony Pictures Entertainment and Spider-Man" },
                                "avatarStack": {
                                  "avatarStackViewModel": {
                                    "avatars": [
                                      { "avatarViewModel": { "image": { "sources": [{ "url": "https://img/sony.jpg" }] } } },
                                      { "avatarViewModel": { "image": { "sources": [{ "url": "https://img/spidey.jpg" }] } } }
                                    ]
                                  }
                                },
                                "navigationEndpoint": {
                                  "showDialogCommand": {
                                    "panelLoadingStrategy": {
                                      "inlineContent": {
                                        "dialogViewModel": {
                                          "customContent": {
                                            "listViewModel": {
                                              "listItems": [
                                                {
                                                  "listItemViewModel": {
                                                    "title": {
                                                      "content": "Sony Pictures Entertainment",
                                                      "commandRuns": [
                                                        { "startIndex": 0, "length": 27, "onTap": { "innertubeCommand": { "browseEndpoint": { "browseId": "UCsony" } } } }
                                                      ]
                                                    },
                                                    "subtitle": { "content": "@sonypictures • 8.28M subscribers" },
                                                    "leadingAccessory": {
                                                      "avatarViewModel": { "image": { "sources": [{ "url": "https://img/sony.jpg" }] } }
                                                    }
                                                  }
                                                },
                                                {
                                                  "listItemViewModel": {
                                                    "title": {
                                                      "content": "Spider-Man",
                                                      "commandRuns": [
                                                        { "startIndex": 0, "length": 10, "onTap": { "innertubeCommand": { "browseEndpoint": { "browseId": "UCspidey" } } } }
                                                      ]
                                                    },
                                                    "subtitle": { "content": "@spiderman • 696K subscribers" },
                                                    "leadingAccessory": {
                                                      "avatarViewModel": { "image": { "sources": [{ "url": "https://img/spidey.jpg" }] } }
                                                    }
                                                  }
                                                }
                                              ]
                                            }
                                          }
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            },
                            "attributedDescription": {
                              "content": "Check out /mkbhd and https://example.com",
                              "commandRuns": [
                                {
                                  "startIndex": 10,
                                  "length": 6,
                                  "onTap": {
                                    "innertubeCommand": {
                                      "urlEndpoint": { "url": "https://www.youtube.com/redirect?event=video_description&q=https%3A%2F%2Finstagram.com%2Fmkbhd" }
                                    }
                                  }
                                }
                              ]
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        ).jsonObject
        val info = InnertubeParser.parseWebWatchInfo(response)
        assertEquals("Sony Pictures Entertainment and Spider-Man", info.channelName)
        assertEquals("https://img/sony.jpg", info.channelAvatarUrl)
        assertEquals(2, info.channels.size)
        assertEquals("UCsony", info.channels[0].channelId)
        assertEquals("@sonypictures • 8.28M subscribers", info.channels[0].subtitle)
        assertEquals("UCspidey", info.channels[1].channelId)
        assertEquals("https://img/spidey.jpg", info.channels[1].avatarUrl)
        assertEquals(1, info.descriptionLinks.size)
        assertEquals("https://instagram.com/mkbhd", info.descriptionLinks[0].url)
    }
}
