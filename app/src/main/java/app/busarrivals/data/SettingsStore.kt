package app.busarrivals.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer

data class Settings(
    val theme: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = false,
    val lang: Lang = Lang.En,
    val uiLang: app.busarrivals.UiLang = app.busarrivals.UiLang.Auto,
    val autoUpdate: Boolean = true,
    val sort: ArrivalSort = ArrivalSort.Next,
)

private val Context.dataStore by preferencesDataStore("busarrivals")

class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val lang = stringPreferencesKey("lang")
        val uiLang = stringPreferencesKey("ui_lang")
        val autoUpdate = booleanPreferencesKey("auto_update")
        val sort = stringPreferencesKey("sort")
        val stop = stringPreferencesKey("stop")
        val favStops = stringPreferencesKey("fav_stops")
        val favRoutes = stringPreferencesKey("fav_routes")
        val lastUpdateCheck = longPreferencesKey("update_checked_at")
        val lastNotified = stringPreferencesKey("update_notified")
    }

    private inline fun <reified E : Enum<E>> enumOf(v: String?, default: E): E = v?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            theme = enumOf(p[K.theme], ThemeMode.System),
            dynamicColor = p[K.dynamic] ?: false,
            // First run: stop names in the phone's language.
            lang = enumOf(p[K.lang], if (java.util.Locale.getDefault().language == "zh") Lang.Tc else Lang.En),
            uiLang = enumOf(p[K.uiLang], app.busarrivals.UiLang.Auto),
            autoUpdate = p[K.autoUpdate] ?: true,
            sort = enumOf(p[K.sort], ArrivalSort.Next),
        )
    }

    suspend fun setTheme(v: ThemeMode) = context.dataStore.edit { it[K.theme] = v.name }
    suspend fun setDynamic(v: Boolean) = context.dataStore.edit { it[K.dynamic] = v }
    suspend fun setLang(v: Lang) = context.dataStore.edit { it[K.lang] = v.name }
    suspend fun setUiLang(v: app.busarrivals.UiLang) = context.dataStore.edit { it[K.uiLang] = v.name }
    suspend fun setAutoUpdate(v: Boolean) = context.dataStore.edit { it[K.autoUpdate] = v }
    suspend fun setSort(v: ArrivalSort) = context.dataStore.edit { it[K.sort] = v.name }

    /** The stop on the Stop tab, kept so it's still there after Android ends the app. */
    val stop: Flow<Stop?> = context.dataStore.data.map { p -> p[K.stop]?.let { runCatching { json.decodeFromString(Stop.serializer(), it) }.getOrNull() } }
    suspend fun setStop(s: Stop) = context.dataStore.edit { it[K.stop] = json.encodeToString(Stop.serializer(), s) }

    private val stopsSer = ListSerializer(FavStop.serializer())
    private val routesSer = ListSerializer(FavRoute.serializer())
    private fun favStopsOf(raw: String?) = raw?.let { runCatching { json.decodeFromString(stopsSer, it) }.getOrNull() }.orEmpty()
    private fun favRoutesOf(raw: String?) = raw?.let { runCatching { json.decodeFromString(routesSer, it) }.getOrNull() }.orEmpty()

    val favStops: Flow<List<FavStop>> = context.dataStore.data.map { favStopsOf(it[K.favStops]) }
    val favRoutes: Flow<List<FavRoute>> = context.dataStore.data.map { favRoutesOf(it[K.favRoutes]) }

    /** Adds the stop if it isn't a favourite, removes it if it is. Returns true when it's now a favourite. */
    suspend fun toggleFavStop(s: FavStop): Boolean {
        var added = false
        context.dataStore.edit { p ->
            val cur = favStopsOf(p[K.favStops])
            added = cur.none { it.key == s.key }
            p[K.favStops] = json.encodeToString(stopsSer, if (added) cur + s else cur.filterNot { it.key == s.key })
        }
        return added
    }

    suspend fun toggleFavRoute(r: FavRoute): Boolean {
        var added = false
        context.dataStore.edit { p ->
            val cur = favRoutesOf(p[K.favRoutes])
            added = cur.none { it.key == r.key }
            p[K.favRoutes] = json.encodeToString(routesSer, if (added) cur + r else cur.filterNot { it.key == r.key })
        }
        return added
    }

    suspend fun editFavStops(f: (List<FavStop>) -> List<FavStop>) = context.dataStore.edit { p -> p[K.favStops] = json.encodeToString(stopsSer, f(favStopsOf(p[K.favStops]))) }
    suspend fun editFavRoutes(f: (List<FavRoute>) -> List<FavRoute>) = context.dataStore.edit { p -> p[K.favRoutes] = json.encodeToString(routesSer, f(favRoutesOf(p[K.favRoutes]))) }

    /** Re-saves favourites (and the open stop) whose stop was merged into another; see [StopMerge.migrate]. */
    suspend fun migrateStops(find: (String) -> Stop?) = context.dataStore.edit { p ->
        StopMerge.migrate(favStopsOf(p[K.favStops]), favRoutesOf(p[K.favRoutes]), find)?.let { (st, ro) ->
            p[K.favStops] = json.encodeToString(stopsSer, st)
            p[K.favRoutes] = json.encodeToString(routesSer, ro)
        }
        p[K.stop]?.let { raw -> runCatching { json.decodeFromString(Stop.serializer(), raw) }.getOrNull() }?.let { open ->
            find(open.key)?.takeIf { it.co == open.co && (it.key != open.key || it.alt != open.alt || it.other != open.other) }
                ?.let { p[K.stop] = json.encodeToString(Stop.serializer(), it) }
        }
    }

    suspend fun lastUpdateCheck(): Long = context.dataStore.data.first()[K.lastUpdateCheck] ?: 0L
    suspend fun setLastUpdateCheck(v: Long) = context.dataStore.edit { it[K.lastUpdateCheck] = v }
    suspend fun lastNotifiedVersion(): String? = context.dataStore.data.first()[K.lastNotified]
    suspend fun setLastNotifiedVersion(v: String) = context.dataStore.edit { it[K.lastNotified] = v }

    /** Wipes every saved preference. Tests use it to start from a clean slate; DataStore is shared by the whole process. */
    suspend fun clearAll() = context.dataStore.edit { it.clear() }
}
