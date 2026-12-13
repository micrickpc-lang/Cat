package dev.cat.browser

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

private val Context.catPreferences by preferencesDataStore("cat_preferences")

internal enum class Appearance(@StringRes val label: Int) {
    System(R.string.follow_system), Light(R.string.light), Dark(R.string.dark);

    fun dark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}

internal enum class WebsiteAppearance(@StringRes val label: Int) {
    Browser(R.string.follow_browser), System(R.string.follow_system),
    Light(R.string.always_light), Dark(R.string.always_dark);

    fun resolve(browserDark: Boolean): Appearance = when (this) {
        Browser -> if (browserDark) Appearance.Dark else Appearance.Light
        System -> Appearance.System
        Light -> Appearance.Light
        Dark -> Appearance.Dark
    }
}

internal enum class AppLanguage(@StringRes val label: Int, val tag: String?) {
    System(R.string.follow_system, null), English(R.string.english, "en"), Russian(R.string.russian, "ru")
}

internal data class BrowserPreferencesState(
    val search: SearchConfiguration = SearchConfiguration(),
    val appearance: Appearance = Appearance.System,
    val websiteAppearance: WebsiteAppearance = WebsiteAppearance.Browser,
    val language: AppLanguage = AppLanguage.System,
    val lightweight: Boolean = false,
    val shortcuts: List<SiteShortcut> = SiteShortcut.defaults,
    val available: Boolean = true,
)

internal class BrowserPreferences(private val data: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.catPreferences)

    val state: Flow<BrowserPreferencesState> = data.data.map(::read).catch { error ->
        if (error !is IOException) throw error
        emit(BrowserPreferencesState(available = false))
    }

    suspend fun selectEngine(id: String) = updateSearch { it.select(id) }

    suspend fun saveEngine(id: String?, name: String, template: String) {
        require(SearchEngine.validCustom(name, template))
        updateSearch { current ->
            val engine = SearchEngine(id ?: "custom-${UUID.randomUUID()}", name, template)
            val custom = if (id == null) current.custom + engine else current.custom.map {
                if (it.id == id) engine else it
            }
            current.copy(custom = custom)
        }
    }

    suspend fun removeEngine(id: String) = updateSearch { it.remove(id) }

    suspend fun resetSearch() {
        data.edit { prefs ->
            prefs.remove(selected)
            prefs.remove(engines)
        }
    }

    suspend fun setAppearance(mode: Appearance) {
        data.edit { it[appearance] = mode.name }
    }

    suspend fun setLightweight(enabled: Boolean) {
        data.edit { it[lightweight] = enabled }
    }

    suspend fun setWebsiteAppearance(mode: WebsiteAppearance) {
        data.edit { it[websiteAppearance] = mode.name }
    }

    suspend fun setLanguage(mode: AppLanguage) {
        data.edit { it[language] = mode.name }
    }

    suspend fun addShortcut(name: String, address: String) {
        val shortcut = checkNotNull(SiteShortcut.custom(name, address))
        updateShortcuts { current ->
            if (current.size < SiteShortcut.limit && current.none { it.url == shortcut.url }) current + shortcut
            else current
        }
    }

    suspend fun removeShortcut(url: String) {
        updateShortcuts { current -> current.filterNot { it.url == url } }
    }

    private suspend fun updateShortcuts(change: (List<SiteShortcut>) -> List<SiteShortcut>) {
        data.edit { prefs ->
            prefs[shortcuts] = JSONArray().apply {
                for (shortcut in change(readShortcuts(prefs))) put(JSONObject().apply {
                    put("name", shortcut.name)
                    put("url", shortcut.url)
                })
            }.toString()
        }
    }

    private fun readShortcuts(prefs: Preferences): List<SiteShortcut> {
        val stored = prefs[shortcuts] ?: return SiteShortcut.defaults
        return try {
            val array = JSONArray(stored)
            buildList {
                for (index in 0 until minOf(array.length(), SiteShortcut.limit)) {
                    val json = array.optJSONObject(index) ?: continue
                    SiteShortcut.custom(json.optString("name"), json.optString("url"))?.let(::add)
                }
            }
        } catch (_: org.json.JSONException) {
            SiteShortcut.defaults
        }
    }

    private suspend fun updateSearch(change: (SearchConfiguration) -> SearchConfiguration) {
        data.edit { prefs ->
            val search = change(read(prefs).search)
            prefs[selected] = search.selected.id
            prefs[engines] = JSONArray().apply {
                for (engine in search.custom) put(JSONObject().apply {
                    put("id", engine.id)
                    put("name", engine.name)
                    put("template", engine.template)
                })
            }.toString()
        }
    }

    private fun read(prefs: Preferences): BrowserPreferencesState {
        val custom = try {
            val array = JSONArray(prefs[engines] ?: "[]")
            buildList {
                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    val engine = SearchEngine(json.optString("id"), json.optString("name"), json.optString("template"))
                    if (engine.id.startsWith("custom-") && SearchEngine.validCustom(engine.name, engine.template)) {
                        add(engine)
                    }
                }
            }.distinctBy { it.id }
        } catch (_: org.json.JSONException) {
            emptyList()
        }
        return BrowserPreferencesState(
            search = SearchConfiguration(prefs[selected] ?: SearchEngine.default.id, custom),
            appearance = Appearance.entries.find { it.name == prefs[appearance] } ?: Appearance.System,
            websiteAppearance = WebsiteAppearance.entries.find { it.name == prefs[websiteAppearance] }
                ?: WebsiteAppearance.Browser,
            language = AppLanguage.entries.find { it.name == prefs[language] } ?: AppLanguage.System,
            lightweight = prefs[lightweight] ?: false,
            shortcuts = readShortcuts(prefs),
        )
    }

    private companion object {
        val selected = stringPreferencesKey("search_engine")
        val engines = stringPreferencesKey("custom_search_engines")
        val appearance = stringPreferencesKey("appearance")
        val websiteAppearance = stringPreferencesKey("website_appearance")
        val language = stringPreferencesKey("app_language")
        val lightweight = booleanPreferencesKey("lightweight_glass")
        val shortcuts = stringPreferencesKey("shortcut_sites")
    }
}
