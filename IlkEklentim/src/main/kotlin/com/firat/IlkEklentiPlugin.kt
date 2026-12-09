
package com.firat

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.Toast

import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType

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
                .setMessage("TMDB kısa API Key anahtarını gir.")
                .setView(input)
                .setPositiveButton("Kaydet") { _, _ ->
                    prefs.edit()
                        .putString("tmdb_api_key", input.text.toString().trim())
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

        registerMainAPI(IlkSaglayici())
    }
}

class IlkSaglayici : MainAPI() {
    override var mainUrl = "https://api.themoviedb.org/3"
    override var name = "Firat Film"
    override val hasMainPage = false
    override var lang = "tr"
    override val supportedTypes = setOf(TvType.Movie)
}
