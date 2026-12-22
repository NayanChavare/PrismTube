package com.music.bitchord.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CommentsParserTest {

    @Test
    fun parseWebCommentsExtractsActionsRepliesBadgesSortAndCreateParams() {
        val raw = """
            {
              "onResponseReceivedEndpoints": [
                {
                  "reloadContinuationItemsCommand": {
                    "continuationItems": [
                      {
                        "commentsHeaderRenderer": {
                          "createRenderer": {
                            "commentSimpleboxRenderer": {
                              "submitButton": {
                                "buttonRenderer": {
                                  "serviceEndpoint": {
                                    "createCommentEndpoint": {
                                      "createCommentParams": "CREATE_TOP_TOKEN"
                                    }
                                  }
                                }
                              }
                            }
                          },
                          "sortMenu": {
                            "sortFilterSubMenuRenderer": {
                              "subMenuItems": [
                                { "title": "Top", "serviceEndpoint": { "continuationCommand": { "token": "SORT_TOP" } } },
                                { "title": "Newest", "serviceEndpoint": { "continuationCommand": { "token": "SORT_NEW" } } }
                              ]
                            }
                          }
                        }
                      },
                      {
                        "commentThreadRenderer": {
                          "commentViewModel": {
                            "commentViewModel": {
                              "commentKey": "CK1",
                              "toolbarStateKey": "TS1",
                              "toolbarSurfaceKey": "SF1",
                              "pinnedText": "Pinned by Creator"
                            }
                          },
                          "replies": {
                            "commentRepliesRenderer": {
                              "contents": [
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": {
                                      "continuationCommand": { "token": "REPLIES_TOK_1" }
                                    }
                                  }
                                }
                              ]
                            }
                          }
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "NEXT_PAGE_TOK" }
                          }
                        }
                      }
                    ]
                  }
                }
              ],
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "entityKey": "CK1",
                      "payload": {
                        "commentEntityPayload": {
                          "properties": {
                            "commentId": "c1",
                            "publishedTime": "2 hours ago",
                            "content": { "content": "Awesome video!" }
                          },
                          "author": {
                            "displayName": "@creator",
                            "avatarThumbnailUrl": "//example.com/a.jpg",
                            "isCreator": true
                          },
                          "toolbar": {
                            "likeCountNotliked": "42",
                            "likeCountLiked": "43",
                            "replyCount": "5"
                          }
                        }
                      }
                    },
                    {
                      "entityKey": "TS1",
                      "payload": {
                        "engagementToolbarStateEntityPayload": {
                          "likeState": "TOOLBAR_LIKE_STATE_LIKED",
                          "heartState": "TOOLBAR_HEART_STATE_HEARTED"
                        }
                      }
                    },
                    {
                      "entityKey": "SF1",
                      "payload": {
                        "engagementToolbarSurfaceEntityPayload": {
                          "likeCommand": { "innertubeCommand": { "performCommentActionEndpoint": { "action": "LIKE_ACT" } } },
                          "unlikeCommand": { "innertubeCommand": { "performCommentActionEndpoint": { "action": "UNLIKE_ACT" } } },
                          "dislikeCommand": { "innertubeCommand": { "performCommentActionEndpoint": { "action": "DISLIKE_ACT" } } },
                          "undislikeCommand": { "innertubeCommand": { "performCommentActionEndpoint": { "action": "UNDISLIKE_ACT" } } },
                          "replyCommand": {
                            "innertubeCommand": {
                              "createCommentReplyDialogEndpoint": {
                                "dialog": {
                                  "commentReplyDialogRenderer": {
                                    "replyButton": {
                                      "buttonRenderer": {
                                        "serviceEndpoint": {
                                          "createCommentReplyEndpoint": {
                                            "createReplyParams": "REPLY_PARAMS_1"
                                          }
                                        }
                                      }
                                    }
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
        """.trimIndent()
        val parsed = InnertubeParser.parseWebComments(Json.parseToJsonElement(raw).jsonObject)
        assertEquals("CREATE_TOP_TOKEN", parsed.createCommentParams)
        assertEquals("NEXT_PAGE_TOK", parsed.continuation)
        assertEquals(listOf("Top" to "SORT_TOP", "Newest" to "SORT_NEW"), parsed.sortTokens)
        assertEquals(1, parsed.comments.size)
        val c = parsed.comments.first()
        assertEquals("c1", c.id)
        assertEquals("@creator", c.author)
        assertEquals("https://example.com/a.jpg", c.authorAvatarUrl)
        assertEquals("42", c.likeCountText)
        assertEquals("43", c.likedCountText)
        assertTrue(c.isLiked)
        assertTrue(c.isPinned)
        assertTrue(c.isHearted)
        assertTrue(c.isCreator)
        assertEquals("LIKE_ACT", c.likeActionToken)
        assertEquals("UNLIKE_ACT", c.unlikeActionToken)
        assertEquals("DISLIKE_ACT", c.dislikeActionToken)
        assertEquals("UNDISLIKE_ACT", c.undislikeActionToken)
        assertEquals("5", c.replyCountText)
        assertEquals("REPLIES_TOK_1", c.repliesContinuation)
        assertEquals("REPLY_PARAMS_1", c.replyParams)
    }
}
