
package com.firat

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import org.json.JSONObject

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class IlkEklentiPlugin : Plugin() {
    override fun load(context: Context) {
        val prefs = context.getSharedPreferences(
            "firat_film_settings",
            Context.MODE_PRIVATE
        )

        openSettings = { ctx ->
            val input = EditText(ctx).apply {
                hint = "TMDB API Key"
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true)
                setText(prefs.getString("tmdb_api_key", ""))
            }

            AlertDialog.Builder(ctx)
                .setTitle("Firat Film Ayarları")
                .setMessage("TMDB API Key anahtarını gir.")
                .setView(input)
                .setPositiveButton("Kaydet") { _, _ ->
                    prefs.edit()
                        .putString(
                            "tmdb_api_key",
                            input.text.toString().trim()
                        )
                        .apply()

                    Toast.makeText(
                        ctx,
                        "Anahtar kaydedildi.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNegativeButton("İptal", null)
                .show()
        }

        registerMainAPI(IlkSaglayici(prefs))
    }
}

class IlkSaglayici(
    private val prefs: SharedPreferences
) : MainAPI() {

    override var mainUrl = "https://api.themoviedb.org/3"
    override var name = "Firat Film"
    override var lang = "tr"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)

    override val mainPage = mainPageOf(
        "popular" to "Popüler Filmler"
    )

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse? {

        val apiKey = prefs.getString("tmdb_api_key", "")
            ?.trim()

        if (apiKey.isNullOrBlank()) return null

        return try {
            val url = "$mainUrl/movie/popular" +
                "?api_key=$apiKey" +
                "&language=tr-TR&page=$page"

            val response = app.get(url).text
            val json = JSONObject(response)
            val results = json.getJSONArray("results")

            val movies = (0 until results.length()).mapNotNull { i ->
                val movie = results.getJSONObject(i)
                val id = movie.optInt("id")
                val title = movie.optString("title")
                val poster = movie.optString("poster_path")
                val date = movie.optString("release_date")

                if (id == 0 || title.isBlank()) {
                    null
                } else {
                    newMovieSearchResponse(
                        title,
                        id.toString(),
                        TvType.Movie
                    ) {
                        posterUrl = if (
                            poster.isNotBlank() && poster != "null"
                        ) {
                            "https://image.tmdb.org/t/p/w500$poster"
                        } else null

                        year = date.take(4).toIntOrNull()
                    }
                }
            }

            val totalPages = json.optInt("total_pages", page)

            newHomePageResponse(
                request.name,
                movies,
                page < totalPages
            )

        } catch (e: Exception) {
            null
        }
    }
}
