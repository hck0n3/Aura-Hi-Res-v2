package com.music.innertube.pages

import com.music.innertube.models.ArtistItem
import com.music.innertube.models.MusicCardShelfRenderer
import com.music.innertube.models.MusicResponsiveListItemRenderer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aura row 1241 (owner, beta 19: «casi a todo le puso portada menos algunos artistas»): a YouTube Music artist result keeps its photo
 * through the parser, in a summary row, in the «Artistas» filter and in the top-result card. Fixtures: real WEB_REMIX search answers
 * (2026-12-14, hl=es gl=MX), trimmed to the fields the parser reads, decoded with InnerTube's own JSON settings.
 */
class SearchArtistThumbnailTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val row: MusicResponsiveListItemRenderer = json.decodeFromString(
        """
        {
         "thumbnail": {
          "musicThumbnailRenderer": {
           "thumbnail": {
            "thumbnails": [
             {
              "url": "https://lh3.googleusercontent.com/IlNp_o9GKakp7qtaDAKaDxpW29qtP8sjqQXPcBQ9uAdOUU3AnJdB85xLRiYIGT3FlCmobm6oiMQX4GU=w60-h60-p-l90-rj",
              "width": 60,
              "height": 60
             },
             {
              "url": "https://lh3.googleusercontent.com/IlNp_o9GKakp7qtaDAKaDxpW29qtP8sjqQXPcBQ9uAdOUU3AnJdB85xLRiYIGT3FlCmobm6oiMQX4GU=w120-h120-p-l90-rj",
              "width": 120,
              "height": 120
             }
            ]
           },
           "thumbnailCrop": "MUSIC_THUMBNAIL_CROP_CIRCLE"
          }
         },
         "flexColumns": [
          {
           "musicResponsiveListItemFlexColumnRenderer": {
            "text": {
             "runs": [
              {
               "text": "AC/DC"
              }
             ]
            }
           }
          },
          {
           "musicResponsiveListItemFlexColumnRenderer": {
            "text": {
             "runs": [
              {
               "text": "Artista"
              },
              {
               "text": " • "
              },
              {
               "text": "53 M usuarios mensuales"
              }
             ]
            }
           }
          }
         ],
         "menu": {
          "menuRenderer": {
           "items": [
            {
             "menuNavigationItemRenderer": {
              "text": {
               "runs": [
                {
                 "text": "Aleatorio"
                }
               ]
              },
              "icon": {
               "iconType": "MUSIC_SHUFFLE"
              },
              "navigationEndpoint": {
               "watchPlaylistEndpoint": {
                "playlistId": "RDAODs8vWIQKMflBG8QUQQaUrw",
                "params": "wAEB8gECGAE%3D"
               }
              }
             }
            },
            {
             "menuNavigationItemRenderer": {
              "text": {
               "runs": [
                {
                 "text": "Iniciar mix"
                }
               ]
              },
              "icon": {
               "iconType": "MIX"
              },
              "navigationEndpoint": {
               "watchPlaylistEndpoint": {
                "playlistId": "RDEMDs8vWIQKMflBG8QUQQaUrw",
                "params": "wAEB"
               }
              }
             }
            }
           ]
          }
         },
         "navigationEndpoint": {
          "browseEndpoint": {
           "browseId": "UCVm4YdI3hobkwsHTTOMVJKg",
           "browseEndpointContextSupportedConfigs": {
            "browseEndpointContextMusicConfig": {
             "pageType": "MUSIC_PAGE_TYPE_ARTIST"
            }
           }
          }
         }
        }
        """.trimIndent(),
    )

    private val card: MusicCardShelfRenderer = json.decodeFromString(
        """
        {
         "thumbnail": {
          "musicThumbnailRenderer": {
           "thumbnail": {
            "thumbnails": [
             {
              "url": "https://yt3.googleusercontent.com/VqJfYEB0WmZ8sQ4VIP-hlrZYqsOs12NN-VtCFcTFOi9XRqbiZ4Zhb0JZ2d3-fzIctoMR7raDHFeyNoYa=w60-h60-p-l90-rj",
              "width": 60,
              "height": 60
             },
             {
              "url": "https://yt3.googleusercontent.com/VqJfYEB0WmZ8sQ4VIP-hlrZYqsOs12NN-VtCFcTFOi9XRqbiZ4Zhb0JZ2d3-fzIctoMR7raDHFeyNoYa=w120-h120-p-l90-rj",
              "width": 120,
              "height": 120
             }
            ]
           },
           "thumbnailCrop": "MUSIC_THUMBNAIL_CROP_CIRCLE",
           "thumbnailScale": "MUSIC_THUMBNAIL_SCALE_ASPECT_FILL"
          }
         },
         "title": {
          "runs": [
           {
            "text": "Metallica",
            "navigationEndpoint": {
             "browseEndpoint": {
              "browseId": "UCGexNm_Kw4rdQjLxmpb2EKw",
              "browseEndpointContextSupportedConfigs": {
               "browseEndpointContextMusicConfig": {
                "pageType": "MUSIC_PAGE_TYPE_ARTIST"
               }
              }
             }
            }
           }
          ]
         },
         "subtitle": {
          "runs": [
           {
            "text": "Artista"
           },
           {
            "text": " • "
           },
           {
            "text": "70 M usuarios mensuales"
           }
          ]
         },
         "buttons": [
          {
           "buttonRenderer": {
            "text": {
             "runs": [
              {
               "text": "Aleatorio"
              }
             ]
            },
            "icon": {
             "iconType": "MUSIC_SHUFFLE"
            },
            "command": {
             "watchPlaylistEndpoint": {
              "playlistId": "RDAOAkKpoB62G5Wmtp0nQxfrDg",
              "params": "wAEB8gECGAE%3D"
             }
            }
           }
          },
          {
           "buttonRenderer": {
            "text": {
             "runs": [
              {
               "text": "Mix"
              }
             ]
            },
            "icon": {
             "iconType": "MIX"
            },
            "command": {
             "watchPlaylistEndpoint": {
              "playlistId": "RDEMAkKpoB62G5Wmtp0nQxfrDg",
              "params": "wAEB"
             }
            }
           }
          }
         ],
         "onTap": {
          "browseEndpoint": {
           "browseId": "UCGexNm_Kw4rdQjLxmpb2EKw",
           "browseEndpointContextSupportedConfigs": {
            "browseEndpointContextMusicConfig": {
             "pageType": "MUSIC_PAGE_TYPE_ARTIST"
            }
           }
          }
         }
        }
        """.trimIndent(),
    )

    private val rowPhoto = "https://lh3.googleusercontent.com/IlNp_o9GKakp7qtaDAKaDxpW29qtP8sjqQXPcBQ9uAdOUU3AnJdB85xLRiYIGT3FlCmobm6oiMQX4GU=w120-h120-p-l90-rj"

    @Test
    fun `a summary row keeps the artist photo`() {
        val item = SearchSummaryPage.fromMusicResponsiveListItemRenderer(row)
        assertTrue(item is ArtistItem)
        assertEquals(rowPhoto, item!!.thumbnail)
    }

    @Test
    fun `the artists filter keeps the artist photo`() {
        val item = SearchPage.toYTItem(row)
        assertTrue(item is ArtistItem)
        assertEquals(rowPhoto, item!!.thumbnail)
    }

    @Test
    fun `the top result card keeps the artist photo`() {
        val item = SearchSummaryPage.fromMusicCardShelfRenderer(card)
        assertTrue(item is ArtistItem)
        assertEquals(
            "https://yt3.googleusercontent.com/VqJfYEB0WmZ8sQ4VIP-hlrZYqsOs12NN-VtCFcTFOi9XRqbiZ4Zhb0JZ2d3-fzIctoMR7raDHFeyNoYa=w120-h120-p-l90-rj",
            item!!.thumbnail,
        )
    }
}
