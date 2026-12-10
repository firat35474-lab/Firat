
package com.firat

import android.util.Base64
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.module.kotlin.readValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.nodes.Element
import org.jsoup.Jsoup
import java.util.regex.Pattern

data class AutocompleteItem(
    @JsonProperty("baslik") val baslik: String? = null,
    @JsonProperty("altbaslik") val altbaslik: String? = null,
    @JsonProperty("dizilink") val dizilink: String? = null,
    @JsonProperty("vidresim") val vidresim: String? = null,
    @JsonProperty("yil") val yil: String? = null,
    @JsonProperty("prefix") val prefix: String? = null
)

data class RapidCaption(
    @JsonProperty("kind") val kind: String? = null,
    @JsonProperty("file") val file: String? = null,
    @JsonProperty("label") val label: String? = null
)

data class RapidPayload(
    @JsonProperty("m") val m: String? = null,
    @JsonProperty("i") val i: String? = null,
    @JsonProperty("cm") val cm: String? = null,
    @JsonProperty("tm") val tm: String? = null,
    @JsonProperty("ct") val ct: List<RapidCaption>? = null
)

class FullHDFilmizlesene : MainAPI() {

    override var mainUrl = "https://www.fullhdfilmizlesene.now"
    override var name = "Firat Film"
    override var lang = "tr"
    override val hasMainPage = true
    override val hasQuickSearch = true
    override val supportedTypes = setOf(TvType.Movie)

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"

    private val mapper = jacksonObjectMapper()

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Son Eklenen Filmler",
        "$mainUrl/en-cok-izlenen-filmler/" to "En Çok İzlenen Filmler",
        "$mainUrl/filmizle/turkce-dublaj-filmler-1/" to "Türkçe Dublaj",
        "$mainUrl/filmizle/turkce-altyazili-filmler-1/" to "Türkçe Altyazılı",
        "$mainUrl/filmizle/aksiyon-filmleri/" to "Aksiyon",
        "$mainUrl/filmizle/korku-filmleri/" to "Korku",
        "$mainUrl/filmizle/komedi-filmleri/" to "Komedi"
    )

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {

        val base = request.data.removeSuffix("/")
        val target = if (page <= 1) {
            request.data
        } else {
            "$base/$page"
        }

        val document = app.get(
            target,
            headers = mapOf("User-Agent" to userAgent)
        ).document

        val results = document.select(
            ".list li.film, ul.film-list li, li.film, div.film"
        ).mapNotNull { parseCard(it) }.distinctBy { it.url }

        return newHomePageResponse(request.name, results)
    }

    private fun parseCard(element: Element): SearchResponse? {

        val link = element.selectFirst("a.tt")
            ?: element.selectFirst("a[href*='/film/']")
            ?: element.selectFirst("a")
            ?: return null

        val href = fixUrlNull(link.attr("href")) ?: return null

        val turkishTitle =
            element.selectFirst("span.film-title")?.text()?.trim()

        val originalTitle =
            element.selectFirst("span.kt")?.text()?.trim()

        val rawTitle = link.text().trim()

        val title = when {
            !turkishTitle.isNullOrBlank() &&
                !originalTitle.isNullOrBlank() &&
                !turkishTitle.equals(originalTitle, true) ->
                "$turkishTitle - $originalTitle"

            !turkishTitle.isNullOrBlank() -> turkishTitle

            rawTitle.isNotBlank() ->
                rawTitle.replace(" izle", "").trim()

            else -> return null
        }

        val img = element.selectFirst("picture img")
            ?: element.selectFirst("img")

        val poster = fixUrlNull(
            img?.attr("data-src")?.takeIf { it.isNotBlank() }
                ?: img?.attr("data-original")?.takeIf { it.isNotBlank() }
                ?: img?.attr("src")?.takeIf { it.isNotBlank() }
        )

        val year = element.selectFirst("span.film-yil")
            ?.text()?.filter { it.isDigit() }
            ?.take(4)?.toIntOrNull()

        return newMovieSearchResponse(title, href, TvType.Movie) {
            this.posterUrl = poster
            this.year = year
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {

        val searchUrl =
            "$mainUrl/autocomplete/q.php?q=${query.trim().replace(" ", "+")}&callback="

        val response = app.get(
            searchUrl,
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).parsedSafe<List<AutocompleteItem>>()

        if (!response.isNullOrEmpty()) {
            return response.mapNotNull { item ->

                val slug = item.dizilink?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                val prefix = item.prefix?.takeIf { it.isNotBlank() } ?: "film"
                val url = fixUrl("/$prefix/$slug/")

                val title = when {
                    !item.baslik.isNullOrBlank() &&
                        !item.altbaslik.isNullOrBlank() ->
                        "${item.baslik} (${item.altbaslik})"

                    !item.baslik.isNullOrBlank() -> item.baslik

                    else -> return@mapNotNull null
                }

                newMovieSearchResponse(title, url, TvType.Movie) {
                    this.posterUrl = fixUrlNull(item.vidresim)
                    this.year = item.yil?.filter { it.isDigit() }
                        ?.take(4)?.toIntOrNull()
                }
            }
        }

        val document = app.get(
            "$mainUrl/arama/${query}",
            headers = mapOf("User-Agent" to userAgent)
        ).document

        return document.select("li.film, div.film")
            .mapNotNull { parseCard(it) }
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> {
        return search(query)
    }

    override suspend fun load(url: String): LoadResponse? {

        val document = app.get(
            url,
            headers = mapOf("User-Agent" to userAgent)
        ).document

        val title = document.selectFirst(
            "h1.film-title, h1, div.izle-titles"
        )?.text()?.trim() ?: return null

        val poster = fixUrlNull(
            document.selectFirst("meta[property='og:image']")?.attr("content")
                ?: document.selectFirst("div.film-afis img, img.afis")
                    ?.let {
                        it.attr("data-src").ifBlank {
                            it.attr("src")
                        }
                    }
                ?: document.selectFirst("div img")?.let {
                    it.attr("data-src").ifBlank { it.attr("src") }
                }
        )

        val description = document.selectFirst(
            ".ozet-ic, .film-ozeti, div.film-ozet, div.ozet"
        )?.text()?.trim()
            ?: document.selectFirst("meta[property='og:description']")
                ?.attr("content")

        val year = Regex("""\b(19|20)\d{2}\b""")
            .find(document.text())?.value?.toIntOrNull()

        val rating = document.selectFirst(
            ".imdb, span.imdb, .puanx-puan"
        )?.text()?.trim()

        val tags = document.select(
            "a[rel='category tag'], div.film-tur a"
        ).map { it.text().trim() }.filter { it.isNotBlank() }

        return newMovieLoadResponse(
            title,
            url,
            TvType.Movie,
            url
        ) {
            this.posterUrl = poster
            this.plot = description
            this.year = year
            this.score = Score.from10(rating)
            this.tags = tags
        }
    }

    private fun decodeBase64(value: String): String {
        return try {
            val padded = value + "=".repeat((4 - value.length % 4) % 4)
            String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

    private fun rot13(value: String): String {
        return value.map { c ->
            when (c) {
                in 'a'..'m', in 'A'..'M' -> (c.code + 13).toChar()
                in 'n'..'z', in 'N'..'Z' -> (c.code - 13).toChar()
                else -> c
            }
        }.joinToString("")
    }

    private fun extractScxUrls(html: String): List<String> {

        val pattern = Pattern.compile(
            """var\s+scx\s*=\s*(\{.+?\});""",
            Pattern.DOTALL
        )

        val matcher = pattern.matcher(html)
        if (!matcher.find()) return emptyList()

        val json = matcher.group(1) ?: return emptyList()

        val tokenPattern = Pattern.compile(
            """"([a-zA-Z0-9+/=_-]{10,})""""
        )

        val tokenMatcher = tokenPattern.matcher(json)
        val urls = mutableListOf<String>()

        while (tokenMatcher.find()) {
            val token = tokenMatcher.group(1) ?: continue
            val decoded = decodeBase64(rot13(token))

            if (decoded.startsWith("http://") ||
                decoded.startsWith("https://")) {
                urls.add(decoded)
            } else if (decoded.startsWith("//")) {
                urls.add("https:$decoded")
            }
        }

        return urls.distinct()
    }

    private fun decryptRapidvid(token: String): String {

        return try {
            val reversed = token.reversed()
            val padded = reversed +
                "=".repeat((4 - reversed.length % 4) % 4)

            val bytes = Base64.decode(padded, Base64.DEFAULT)
            val decoded = String(bytes, Charsets.ISO_8859_1)

            val key = "K9L"
            val result = StringBuilder()

            for (i in decoded.indices) {
                val shift = key[i % 3].code % 5 + 1
                result.append((decoded[i].code - shift).toChar())
            }

            decodeBase64(result.toString())

        } catch (e: Exception) {
            ""
        }
    }

    private suspend fun resolveRapidvid(
        url: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {

        return try {

            // RapidVid sayfasına ana sitenin Referer bilgisi gönderilir.
            val html = app.get(
                url,
                headers = mapOf(
                    "User-Agent" to userAgent,
                    "Referer" to "$mainUrl/"
                )
            ).text

            var found = false

            // Yeni RapidVid JSON sistemi
            val p8Token = Regex(
                """window\._p8\s*=\s*['"]([^'"]+)['"]"""
            ).find(html)?.groupValues?.get(1)

            if (!p8Token.isNullOrBlank()) {

                val json = decryptRapidvid(p8Token)

                if (json.isNotBlank()) {
                    val payload = try {
                        mapper.readValue<RapidPayload>(json)
                    } catch (e: Exception) {
                        null
                    }

                    val streams = listOfNotNull(
                        payload?.cm,
                        payload?.tm
                    ).distinct()

                    val streamReferer = "https://rapidvid.org/"

                    for ((index, stream) in streams.withIndex()) {
                        if (stream.startsWith("http")) {
                            callback(
                                newExtractorLink(
                                    source = "RapidVid",
                                    name = if (index == 0)
                                        "RapidVid"
                                    else
                                        "RapidVid Alternatif",
                                    url = stream,
                                    type = ExtractorLinkType.M3U8
                                ) {
                                    this.referer = streamReferer
                                    this.headers = mapOf(
                                        "Referer" to streamReferer,
                                        "User-Agent" to userAgent
                                    )
                                }
                            )
                            found = true
                        }
                    }

                    // JSON içindeki altyazılar
                    for (caption in payload?.ct.orEmpty()) {
                        val file = caption.file?.replace("\\/", "/")

                        if (!file.isNullOrBlank()) {
                            subtitleCallback(
                                SubtitleFile(
                                    lang = caption.label?.trim() ?: "Türkçe",
                                    url = file
                                )
                            )
                        }
                    }
                }
            }

            // Eski RapidVid av(...) sistemi
            if (!found) {

                val avPattern = Regex(
                    """"?file"?\s*:\s*av\(['"]([^'"]+)['"]\)"""
                )

                val token = avPattern.find(html)?.groupValues?.get(1)

                if (!token.isNullOrBlank()) {

                    val stream = decryptRapidvid(token)

                    if (stream.startsWith("http")) {
                        val streamReferer = "https://rapidvid.org/"

                        callback(
                            newExtractorLink(
                                source = "RapidVid",
                                name = "RapidVid",
                                url = stream,
                                type = ExtractorLinkType.M3U8
                            ) {
                                this.referer = streamReferer
                                this.headers = mapOf(
                                    "Referer" to streamReferer,
                                    "User-Agent" to userAgent
                                )
                            }
                        )

                        found = true
                    }
                }
            }

            // Altyazı yedeği
            val tracksPattern = Regex(
                """jwSetup\.tracks\s*=\s*(\[.+?\]);""",
                RegexOption.DOT_MATCHES_ALL
            )

            val tracks = tracksPattern.find(html)?.groupValues?.get(1)

            if (tracks != null) {
                val trackPattern = Regex(
                    """"file"\s*:\s*"([^"]+)"[^}]+?"label"\s*:\s*"([^"]+)""""
                )

                for (match in trackPattern.findAll(tracks)) {
                    val file = match.groupValues[1].replace("\\/", "/")
                    val label = match.groupValues[2]

                    subtitleCallback(
                        SubtitleFile(lang = label, url = file)
                    )
                }
            }

            found

        } catch (e: Exception) {
            false
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {

        val html = app.get(
            data,
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).text

        val document = Jsoup.parse(html, data)
        val candidates = mutableListOf<String>()

        // Sayfadaki iframe bağlantıları
        for (iframe in document.select("iframe")) {
            val src = iframe.attr("data-src")
                .ifBlank { iframe.attr("src") }

            if (src.isNotBlank() &&
                !src.contains("youtube.com") &&
                !src.contains("youtu.be")) {
                fixUrlNull(src)?.let { candidates.add(it) }
            }
        }

        // Gizlenmiş SCX bağlantıları
        candidates.addAll(extractScxUrls(html))

        var found = false

        for (candidate in candidates.distinct()) {

            if (candidate.contains("rapidvid.net") ||
                candidate.contains("rapidvid.org") ||
                candidate.contains("/vx/")) {

                if (resolveRapidvid(
                    candidate,
                    subtitleCallback,
                    callback
                )) {
                    found = true
                }

            } else {
                try {
                    loadExtractor(
                        candidate,
                        data,
                        subtitleCallback
                    ) { link ->
                        found = true
                        callback(link)
                    }
                } catch (e: Exception) {
                    // Diğer oynatıcıları denemeye devam et.
                }
            }
        }

        return found
    }
}
