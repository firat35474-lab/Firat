package com.firat

import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import android.content.Context

@CloudstreamPlugin
class IlkEklentiPlugin: Plugin() {
    override fun load(context: Context) {
        registerMainAPI(IlkSaglayici())
    }
}

class IlkSaglayici : MainAPI() {
    override var mainUrl = "https://example.com"
    override var name = "Ilk Eklentim"
    override val hasMainPage = false
    override var lang = "tr"
    override val supportedTypes = setOf(TvType.Movie)
}
