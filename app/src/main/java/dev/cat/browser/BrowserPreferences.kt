package dev.cat.browser

import android.content.Context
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

internal enum class Appearance(val label: String) { System("Follow system"), Light("Light"), Dark("Dark") }

internal data class BrowserPreferencesState(
    val search: SearchConfiguration = SearchConfiguration(),
    val appearance: Appearance = Appearance.System,
    val lightweight: Boolean = false,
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
            lightweight = prefs[lightweight] ?: false,
        )
    }

    private companion object {
        val selected = stringPreferencesKey("search_engine")
        val engines = stringPreferencesKey("custom_search_engines")
        val appearance = stringPreferencesKey("appearance")
        val lightweight = booleanPreferencesKey("lightweight_glass")
    }
}
