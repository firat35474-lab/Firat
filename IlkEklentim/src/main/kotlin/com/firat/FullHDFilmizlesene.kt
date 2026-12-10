
package com.firat

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.nodes.Element
import org.json.JSONObject

class FullHDFilmizlesene : MainAPI() {

    override var mainUrl = "https://www.fullhdfilmizlesene.now"
    override var name = "Firat Film"
    override var lang = "tr"
    override val hasMainPage = true
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.Movie)

    override val mainPage = mainPageOf(
        "$mainUrl/en-cok-izlenen-filmler-izle-hd/" to "En Çok İzlenenler",
        "$mainUrl/filmizle/imdb-puani-yuksek-filmler-izle-1/" to "IMDB Puanı Yüksek Filmler",
        "$mainUrl/filmizle/aksiyon-filmler-izle-1/" to "Aksiyon",
        "$mainUrl/filmizle/bilim-kurgu-filmleri-izle-1/" to "Bilim Kurgu",
        "$mainUrl/filmizle/gerilim-filmleri-izle-3/" to "Gerilim",
        "$mainUrl/filmizle/gizem-filmleri-izle/" to "Gizem"
    )

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        val document = app.get("${request.data}$page").document

        val movies = document.select("li.film").mapNotNull {
            it.toSearchResult()
        }

        return newHomePageResponse(request.name, movies)
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val title = selectFirst("span.film-title")?.text() ?: return null
        val href = fixUrlNull(selectFirst("a")?.attr("href")) ?: return null
        val poster = fixUrlNull(selectFirst("img")?.attr("data-src"))
        val score = selectFirst("span.imdb")?.text()?.trim()

        return newMovieSearchResponse(title, href, TvType.Movie) {
            posterUrl = poster
            this.score = Score.from10(score)
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val document = app.get("$mainUrl/arama/${query}").document

        return document.select("li.film").mapNotNull {
            it.toSearchResult()
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val document = app.get(url).document

        val title = document.selectFirst("div[class=izle-titles]")
            ?.text()?.trim() ?: return null

        val poster = fixUrlNull(
            document.selectFirst("div img")?.attr("data-src")
        )

        val year = document.selectFirst("div.dd a.category")
            ?.text()?.split(" ")?.firstOrNull()?.toIntOrNull()

        val description = document.selectFirst("div.ozet-ic > p")?.text()

        val tags = document.select("a[rel='category tag']")
            .map { it.text() }

        val rating = document.selectFirst("div.puanx-puan")
            ?.text()?.split(" ")?.lastOrNull()

        val duration = document.selectFirst("span.sure")
            ?.text()?.split(" ")?.firstOrNull()?.toIntOrNull()

        return newMovieLoadResponse(title, url, TvType.Movie, url) {
            posterUrl = poster
            this.year = year
            plot = description
            this.tags = tags
            score = Score.from10(rating)
            this.duration = duration
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {

        val document = app.get(data).document
        var found = false

        val scripts = document.select("script")

        for (script in scripts) {

            val scriptText = script.data().ifBlank {
                script.html()
            }

            val scxData = Regex(
                """scx\s*=\s*(\{.*?});""",
                setOf(RegexOption.DOT_MATCHES_ALL)
            ).find(scriptText)?.groupValues?.get(1) ?: continue

            val json = try {
                JSONObject(scxData)
            } catch (_: Exception) {
                continue
            }

            val keys = listOf(
                "atom", "advid", "advidprox", "proton",
                "fast", "fastly", "tr", "en"
            )

            for (key in keys) {

                val sx = json.optJSONObject(key)
                    ?.optJSONObject("sx") ?: continue

                val t = sx.opt("t") ?: continue

                val encodedLinks = when (t) {
                    is org.json.JSONArray ->
                        (0 until t.length()).map { t.optString(it) }

                    is JSONObject ->
                        t.keys().asSequence()
                            .map { t.optString(it) }
                            .toList()

                    else -> emptyList()
                }

                for (encoded in encodedLinks) {
                    try {

                        val decodedRot = encoded.map { c ->
                            when (c) {
                                in 'a'..'z' ->
                                    ((c - 'a' + 13) % 26 + 'a'.code).toChar()

                                in 'A'..'Z' ->
                                    ((c - 'A' + 13) % 26 + 'A'.code).toChar()

                                else -> c
                            }
                        }.joinToString("")

                        val finalUrl = String(
                            android.util.Base64.decode(
                                decodedRot,
                                android.util.Base64.DEFAULT
                            )
                        )

                        if (!finalUrl.startsWith("http")) {
                            continue
                        }

                        val extractorUrl =
                            if (finalUrl.contains("turbo.imgz.me")) {
                                "$key||$finalUrl"
                            } else {
                                finalUrl
                            }

                        loadExtractor(
                            extractorUrl,
                            "$mainUrl/",
                            subtitleCallback,
                            callback
                        )

                        found = true

                    } catch (_: Exception) {
                        continue
                    }
                }
            }
        }

        return found
    }
}
