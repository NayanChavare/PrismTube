package com.music.bitchord.data.innertube

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HomeMixAndSearchAvatarParserTest {

    @Test
    fun searchChannelAndVideoNormalizeProtocolRelativeChannelAvatars() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "channelRenderer": {
                                  "channelId": "UCchan1",
                                  "title": { "simpleText": "SonyMusicIndiaVEVO" },
                                  "subscriberCountText": { "simpleText": "40M subscribers" },
                                  "thumbnail": {
                                    "thumbnails": [
                                      { "url": "//yt3.googleusercontent.com/chan=s176-c-k-c0x00ffffff-no-rj" }
                                    ]
                                  }
                                }
                              },
                              {
                                "videoRenderer": {
                                  "videoId": "vid12345678",
                                  "title": { "runs": [{ "text": "Sample Video" }] },
                                  "ownerText": {
                                    "runs": [{
                                      "text": "Sample Channel",
                                      "navigationEndpoint": { "browseEndpoint": { "browseId": "UCvidChan" } }
                                    }]
                                  },
                                  "lengthText": { "simpleText": "4:20" },
                                  "thumbnail": { "thumbnails": [{ "url": "https://i.ytimg.com/vi/vid12345678/hqdefault.jpg" }] },
                                  "channelThumbnailSupportedRenderers": {
                                    "channelThumbnailWithLinkRenderer": {
                                      "thumbnail": {
                                        "thumbnails": [
                                          { "url": "//yt3.ggpht.com/avatar=s68-c-k-c0x00ffffff-no-rj" }
                                        ]
                                      }
                                    }
                                  }
                                }
                              }
                            ]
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

        val page = InnertubeParser.parseWebVideoSearchPage(payload)
        val browseRows = page.rows.filterIsInstance<SearchResult.Browse>().map { it.item }
        val trackRows = page.rows.filterIsInstance<SearchResult.Track>().map { it.song }
        assertEquals(1, browseRows.size)
        assertEquals(BrowseType.ARTIST, browseRows.first().type)
        assertEquals("https://yt3.googleusercontent.com/chan=s176-c-k-c0x00ffffff-no-rj", browseRows.first().thumbnailUrl)
        assertEquals(1, trackRows.size)
        assertEquals("https://yt3.ggpht.com/avatar=s68-c-k-c0x00ffffff-no-rj", trackRows.first().channelAvatarUrl)
    }

    @Test
    fun parseWebHomeExtractsMixLockupAndPersonalizationFeedbackTokens() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "richGridRenderer": {
                            "contents": [
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "videoRenderer": {
                                      "videoId": "homeVid1",
                                      "title": { "runs": [{ "text": "Home Track" }] },
                                      "ownerText": {
                                        "runs": [{
                                          "text": "Home Channel",
                                          "navigationEndpoint": { "browseEndpoint": { "browseId": "UChome1" } }
                                        }]
                                      },
                                      "thumbnail": { "thumbnails": [{ "url": "https://i.ytimg.com/vi/homeVid1/hqdefault.jpg" }] },
                                      "menu": {
                                        "menuRenderer": {
                                          "items": [
                                            {
                                              "menuServiceItemRenderer": {
                                                "text": { "simpleText": "Not interested" },
                                                "serviceEndpoint": { "feedbackEndpoint": { "feedbackToken": "tok-not-interested" } }
                                              }
                                            },
                                            {
                                              "menuServiceItemRenderer": {
                                                "text": { "simpleText": "Don't recommend channel" },
                                                "serviceEndpoint": { "feedbackEndpoint": { "feedbackToken": "tok-no-channel" } }
                                              }
                                            }
                                          ]
                                        }
                                      }
                                    }
                                  }
                                }
                              },
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "lockupViewModel": {
                                      "contentId": "RDMix999",
                                      "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                                      "rendererContext": {
                                        "commandContext": {
                                          "onTap": {
                                            "innertubeCommand": {
                                              "watchEndpoint": {
                                                "videoId": "mixSeed1",
                                                "playlistId": "RDMix999"
                                              }
                                            }
                                          }
                                        }
                                      },
                                      "metadata": {
                                        "lockupMetadataViewModel": {
                                          "title": { "content": "My Mix" },
                                          "metadata": {
                                            "contentMetadataViewModel": {
                                              "metadataRows": [
                                                { "metadataParts": [{ "text": { "content": "Mix" } }] }
                                              ]
                                            }
                                          }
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
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val shelves = InnertubeParser.parseWebHome(payload, "Home")
        assertEquals(1, shelves.size)
        val items = shelves.first().items
        assertEquals(2, items.size)

        val videoItem = items[0]
        assertEquals("homeVid1", videoItem.videoId)
        assertEquals("tok-not-interested", videoItem.feedbackToken)
        assertEquals("tok-no-channel", videoItem.channelFeedbackToken)

        val mixItem = items[1]
        assertEquals("mixSeed1", mixItem.videoId)
        assertEquals("RDMix999", mixItem.browseId)
        assertEquals("My Mix", mixItem.title)
    }

    @Test
    fun parseWebPlaylistSongsHandlesMixPlaylistPanelVideoRenderer() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "playlist": {
                    "playlist": {
                      "contents": [
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "mixVidA",
                            "title": { "simpleText": "Mix Track A" },
                            "shortBylineText": {
                              "runs": [{
                                "text": "Artist A",
                                "navigationEndpoint": { "browseEndpoint": { "browseId": "UCartistA" } }
                              }]
                            },
                            "lengthText": { "simpleText": "3:15" },
                            "thumbnail": { "thumbnails": [{ "url": "https://i.ytimg.com/vi/mixVidA/hqdefault.jpg" }] }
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

        val songs = InnertubeParser.parseWebPlaylistSongs(payload)
        assertEquals(1, songs.size)
        val track = songs.first()
        assertEquals("mixVidA", track.videoId)
        assertEquals("Artist A", track.artist)
        assertEquals("UCartistA", track.artistId)
        assertNotNull(track.thumbnailUrl)
    }

    @Test
    fun parseWebPlaylistSongsIgnoresSidebarLockupsWhenPlaylistPanelExists() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "secondaryResults": {
                    "secondaryResults": {
                      "results": [
                        {
                          "lockupViewModel": {
                            "contentId": "sidebarWrong1",
                            "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                            "metadata": {
                              "lockupMetadataViewModel": {
                                "title": { "content": "Unrelated Sidebar Video" }
                              }
                            },
                            "rendererContext": {
                              "commandContext": {
                                "onTap": {
                                  "innertubeCommand": {
                                    "watchEndpoint": { "videoId": "sidebarWrong1" }
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  },
                  "playlist": {
                    "playlist": {
                      "contents": [
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "mixSeed1",
                            "title": { "simpleText": "Sabrina Carpenter - Taste" },
                            "shortBylineText": { "runs": [{ "text": "Sabrina Carpenter" }] },
                            "lengthText": { "simpleText": "3:19" },
                            "thumbnail": { "thumbnails": [{ "url": "https://i.ytimg.com/vi/mixSeed1/hqdefault.jpg" }] }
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

        val songs = InnertubeParser.parseWebPlaylistSongs(payload)
        assertEquals(listOf("mixSeed1"), songs.map { it.videoId })
    }

    @Test
    fun searchOfficialArtistCardAndLockupCommandRunsPropagateAvatar() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "itemSectionRenderer": {
                            "contents": [
                              {
                                "officialCardViewModel": {
                                  "header": {
                                    "pageHeaderViewModel": {
                                      "title": {
                                        "dynamicTextViewModel": {
                                          "text": { "content": "Billie Eilish" },
                                          "rendererContext": {
                                            "commandContext": {
                                              "onTap": {
                                                "innertubeCommand": {
                                                  "browseEndpoint": { "browseId": "UCiGm_E4ZwYSHV3bcW1pnSeQ" }
                                                }
                                              }
                                            }
                                          }
                                        }
                                      },
                                      "image": {
                                        "contentPreviewImageViewModel": {
                                          "image": {
                                            "sources": [
                                              { "url": "https://yt3.ggpht.com/billie=s176-c-k", "width": 176, "height": 176 }
                                            ]
                                          }
                                        }
                                      },
                                      "metadata": {
                                        "contentMetadataViewModel": {
                                          "metadataRows": [
                                            { "metadataParts": [{ "text": { "content": "@BillieEilish" } }] },
                                            { "metadataParts": [{ "text": { "content": "58.8M subscribers" } }] }
                                          ]
                                        }
                                      }
                                    }
                                  },
                                  "contents": [
                                    {
                                      "horizontalShelfViewModel": {
                                        "items": [
                                          {
                                            "lockupViewModel": {
                                              "contentId": "V1Pl8CzNzCw",
                                              "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                              "metadata": {
                                                "lockupMetadataViewModel": {
                                                  "title": { "content": "Billie Eilish, Khalid - lovely" },
                                                  "metadata": {
                                                    "contentMetadataViewModel": {
                                                      "metadataRows": [
                                                        {
                                                          "metadataParts": [{
                                                            "text": {
                                                              "content": "Billie Eilish",
                                                              "commandRuns": [{
                                                                "onTap": {
                                                                  "innertubeCommand": {
                                                                    "browseEndpoint": { "browseId": "UCiGm_E4ZwYSHV3bcW1pnSeQ" }
                                                                  }
                                                                }
                                                              }]
                                                            }
                                                          }]
                                                        }
                                                      ]
                                                    }
                                                  }
                                                }
                                              }
                                            }
                                          }
                                        ]
                                      }
                                    }
                                  ]
                                }
                              }
                            ]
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

        val page = InnertubeParser.parseWebVideoSearchPage(payload)
        val browse = page.rows.filterIsInstance<SearchResult.Browse>().map { it.item }
        val tracks = page.rows.filterIsInstance<SearchResult.Track>().map { it.song }

        assertEquals(1, browse.size)
        assertEquals("UCiGm_E4ZwYSHV3bcW1pnSeQ", browse.first().browseId)
        assertEquals("https://yt3.ggpht.com/billie=s176-c-k", browse.first().thumbnailUrl)
        assertEquals(1, tracks.size)
        assertEquals("V1Pl8CzNzCw", tracks.first().videoId)
        assertEquals("UCiGm_E4ZwYSHV3bcW1pnSeQ", tracks.first().artistId)
        assertEquals("https://yt3.ggpht.com/billie=s176-c-k", tracks.first().channelAvatarUrl)
    }

    @Test
    fun homeLockupWithoutDecoratedAvatarExtractsChannelIdFromCommandRuns() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "richGridRenderer": {
                            "contents": [
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "lockupViewModel": {
                                      "contentId": "V9PVRfjEBTI",
                                      "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                      "metadata": {
                                        "lockupMetadataViewModel": {
                                          "title": { "content": "Billie Eilish - BIRDS OF A FEATHER" },
                                          "metadata": {
                                            "contentMetadataViewModel": {
                                              "metadataRows": [
                                                {
                                                  "metadataParts": [{
                                                    "text": {
                                                      "content": "Billie Eilish",
                                                      "commandRuns": [{
                                                        "onTap": {
                                                          "innertubeCommand": {
                                                            "browseEndpoint": { "browseId": "UCiGm_E4ZwYSHV3bcW1pnSeQ" }
                                                          }
                                                        }
                                                      }]
                                                    }
                                                  }]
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
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val shelves = InnertubeParser.parseWebHome(payload, "Home")
        assertEquals(1, shelves.size)
        val item = shelves.first().items.single()
        assertEquals("V9PVRfjEBTI", item.videoId)
        assertEquals("UCiGm_E4ZwYSHV3bcW1pnSeQ", item.channelId)
    }

    @Test
    fun parseWebHomeExcludesTopAndBreakingNewsShelvesFromHome() {
        val payload = Json.parseToJsonElement(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "richGridRenderer": {
                            "contents": [
                              {
                                "richItemRenderer": {
                                  "content": {
                                    "videoRenderer": {
                                      "videoId": "recVid11111",
                                      "title": { "runs": [ { "text": "Recommended Video" } ] }
                                    }
                                  }
                                }
                              },
                              {
                                "richSectionRenderer": {
                                  "content": {
                                    "richShelfRenderer": {
                                      "title": { "runs": [ { "text": "Top news" } ] },
                                      "contents": [
                                        {
                                          "richItemRenderer": {
                                            "content": {
                                              "videoRenderer": {
                                                "videoId": "newsVid2222",
                                                "title": { "runs": [ { "text": "Top News Story" } ] }
                                              }
                                            }
                                          }
                                        }
                                      ]
                                    }
                                  }
                                }
                              },
                              {
                                "richSectionRenderer": {
                                  "content": {
                                    "richShelfRenderer": {
                                      "title": { "runs": [ { "text": "Breaking news" } ] },
                                      "contents": [
                                        {
                                          "richItemRenderer": {
                                            "content": {
                                              "videoRenderer": {
                                                "videoId": "brkVid33333",
                                                "title": { "runs": [ { "text": "Breaking News Clip" } ] }
                                              }
                                            }
                                          }
                                        }
                                      ]
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        ).jsonObject

        val shelves = InnertubeParser.parseWebHome(
            payload,
            defaultTitle = "Recommended",
            excludeNewsShelves = true,
        )
        assertEquals(1, shelves.size)
        assertEquals("Recommended", shelves.first().title)
        assertEquals(listOf("recVid11111"), shelves.first().items.map { it.videoId })
    }
}
