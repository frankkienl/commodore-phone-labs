package nl.frankkie.commodorephonelabs.browser

import android.content.Context
import androidx.core.content.edit
import nl.frankkie.commodorephonelabs.R
import org.json.JSONArray
import org.json.JSONObject

class FavoritesStorage(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadFavorites(): List<Favorite> {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return defaultFavorites()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val title = obj.optString("title").trim()
                    val url = obj.optString("url").trim()
                    if (url.isNotBlank()) {
                        add(
                            Favorite(
                                id = id,
                                title = title.ifBlank { UrlUtils.shortLabelFromUrl(url) },
                                url = url
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            defaultFavorites()
        }
    }

    fun saveFavorites(favorites: List<Favorite>) {
        val array = JSONArray()
        favorites.forEach { fav ->
            val obj = JSONObject().apply {
                put("id", fav.id)
                put("title", fav.title)
                put("url", fav.url)
            }
            array.put(obj)
        }
        prefs.edit { putString(KEY_FAVORITES, array.toString()) }
    }

    private fun defaultFavorites(): List<Favorite> = listOf(
        Favorite(id = "default-ddg", title = "DuckDuckGo", url = "https://duckduckgo.com"),
        Favorite(
            id = "default-wiki",
            title = "Wikipedia",
            url = appContext.getString(R.string.browser_default_wikipedia_url)
        ),
        Favorite(id = "default-nos", title = "NOS", url = "https://nos.nl"),
        Favorite(id = "default-github", title = "GitHub", url = "https://github.com"),
        Favorite(id = "default-maps", title = "Maps", url = "https://maps.google.com"),
        Favorite(
            id = "default-github-frankkie",
            title = "GitHub",
            url = "https://github.com/frankkienl/commodore-phone-labs"
        )
    )

    companion object {
        private const val PREFS_NAME = "mini_browser_prefs"
        private const val KEY_FAVORITES = "favorites_json"
    }
}
