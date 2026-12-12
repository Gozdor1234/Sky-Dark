package com.nate.skydark

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)

    var apiKey by mutableStateOf(prefs.apiKey); private set
    var units by mutableStateOf(prefs.units); private set
    var places by mutableStateOf(prefs.places); private set
    var selected by mutableStateOf(prefs.selected); private set
    var gpsPlace by mutableStateOf(prefs.gpsPlace); private set

    var themeMode by mutableStateOf(prefs.themeMode); private set
    var modern by mutableStateOf(prefs.modern); private set

    var forecast by mutableStateOf<Forecast?>(null); private set
    var yesterday by mutableStateOf<Yesterday?>(null); private set
    private var yesterdayJob: Job? = null
    private var yesterdayJobKey = ""
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var needsPermission by mutableStateOf(false); private set

    var searchResults by mutableStateOf<List<Place>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    var searchError by mutableStateOf<String?>(null); private set

    private var job: Job? = null
    private var loadToken = 0
    private var searchJob: Job? = null

    init {
        if (places.none { it.id == selected } && selected != GPS) selected = GPS
        needsPermission = selected == GPS && !Locate.hasPermission(app)
        loadCache()
        currentCoords?.let { RadarWarmup.warm(it.first, it.second) }
    }

    val placeName: String
        get() = if (selected == GPS) gpsPlace?.name ?: "Current Location"
        else places.firstOrNull { it.id == selected }?.name ?: "Unknown place"

    /** Coordinates of the selected place (last GPS fix for "Current Location"), if known. */
    val currentCoords: Pair<Double, Double>?
        get() = if (selected == GPS) gpsPlace?.let { it.lat to it.lon }
        else places.firstOrNull { it.id == selected }?.let { it.lat to it.lon }

    fun changeThemeMode(m: ThemeMode) {
        prefs.themeMode = m
        themeMode = m
        SkyWidgets.render(getApplication<Application>())
    }

    var widgetTone by mutableStateOf(prefs.widgetTone); private set
    var widgetOpacity by mutableStateOf(prefs.widgetOpacity); private set

    /** Opacity the widget actually uses: the saved value, or the style's default. */
    fun effectiveWidgetOpacity(dark: Boolean): Int =
        widgetOpacity.takeIf { it in 0..100 } ?: SkyWidgets.defaultOpacity(prefs, dark)

    fun changeWidgetTone(tone: String) {
        prefs.widgetTone = tone
        widgetTone = tone
        // A new tone starts from its own default opacity.
        prefs.widgetOpacity = -1
        widgetOpacity = -1
        SkyWidgets.render(getApplication<Application>())
    }

    fun changeWidgetOpacity(percent: Int, redraw: Boolean) {
        prefs.widgetOpacity = percent.coerceIn(0, 100)
        widgetOpacity = prefs.widgetOpacity
        if (redraw) SkyWidgets.render(getApplication<Application>())
    }

    var appIcon by mutableStateOf(AppIcons.current(app)); private set

    fun changeAppIcon(icon: AppIcon) {
        if (icon == appIcon) return
        AppIcons.set(getApplication<Application>(), icon)
        appIcon = icon
    }

    var uiScale by mutableStateOf(prefs.uiScale); private set

    fun changeUiScale(scale: Float) {
        // Snap to 5% steps so 100% is exactly 1.
        prefs.uiScale = (Math.round(scale * 20) / 20f).coerceIn(0.75f, 1.25f)
        uiScale = prefs.uiScale
    }

    var liveSky by mutableStateOf(prefs.liveSky); private set

    fun changeLiveSky(on: Boolean) {
        prefs.liveSky = on
        liveSky = on
    }

    var matchPhoneColors by mutableStateOf(prefs.matchPhoneColors); private set
    var customColorsOn by mutableStateOf(prefs.customColorsOn); private set
    var customColors by mutableStateOf(prefs.customColors); private set

    fun changeMatchPhoneColors(on: Boolean) {
        prefs.matchPhoneColors = on
        matchPhoneColors = on
    }

    fun changeCustomColorsOn(on: Boolean) {
        prefs.customColorsOn = on
        customColorsOn = on
        SkyWidgets.render(getApplication<Application>())
    }

    /** Sets one area's color, or null to go back to the theme's color. */
    fun changeCustomColor(slot: ColorSlot, argb: Int?) {
        prefs.setCustomColor(slot, argb)
        customColors = if (argb == null) customColors - slot else customColors + (slot to argb)
        SkyWidgets.render(getApplication<Application>())
    }

    fun resetCustomColors() {
        prefs.clearCustomColors()
        customColors = emptyMap()
        SkyWidgets.render(getApplication<Application>())
    }

    fun changeModern(on: Boolean) {
        prefs.modern = on
        modern = on
        SkyWidgets.render(getApplication<Application>())
    }

    fun saveApiKey(key: String) {
        val k = key.trim()
        prefs.apiKey = k
        apiKey = k
        error = null
        refresh(force = true)
    }

    fun changeUnits(u: Units) {
        if (u == units) return
        prefs.units = u
        units = u
        forecast = null
        yesterday = null
        loadCache()
        refresh(force = true)
    }

    fun select(id: String) {
        prefs.selected = id
        SkyWidgets.render(getApplication<Application>())
        selected = id
        forecast = null
        yesterday = null
        error = null
        needsPermission = id == GPS && !Locate.hasPermission(getApplication<Application>())
        loadCache()
        refresh(force = false)
    }

    fun addPlace(p: Place) {
        places = places.filterNot { it.id == p.id } + p
        prefs.places = places
        select(p.id)
    }

    fun removePlace(id: String) {
        places = places.filterNot { it.id == id }
        prefs.places = places
        Units.entries.forEach { prefs.dropCache("$id|${it.code}") }
        if (selected == id) select(GPS)
    }

    fun permissionGranted() {
        needsPermission = false
        if (selected == GPS) refresh(force = true)
    }

    fun search(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searching = true
            searchError = null
            try {
                searchResults = Locate.search(query)
                if (searchResults.isEmpty()) searchError = "No places found."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchError = "Search failed. Check your connection."
            } finally {
                searching = false
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchResults = emptyList()
        searchError = null
        searching = false
    }

    private fun cacheKey() = "$selected|${units.code}"

    private fun loadCache() {
        val (time, json) = prefs.cache(cacheKey()) ?: return
        forecast = runCatching { PirateWeather.parse(JSONObject(json), units, time) }.getOrNull()
        forecast?.let { loadYesterday(it, currentCoords) }
    }

    /** Fetches a new forecast unless the one on screen is under 10 minutes old (force skips that check). */
    fun refresh(force: Boolean) {
        if (apiKey.isBlank()) return
        val f = forecast
        if (!force && f != null && System.currentTimeMillis() - f.fetchedAt < 10 * 60_000) return
        if (!force && job?.isActive == true) return
        job?.cancel()
        val key = cacheKey()
        val u = units
        val token = ++loadToken
        loading = true
        job = viewModelScope.launch {
            try {
                val coords = coordinates() ?: return@launch
                val now = System.currentTimeMillis()
                val json = Net.getJson(PirateWeather.url(apiKey, coords.first, coords.second, u))
                val parsed = withContext(Dispatchers.Default) { PirateWeather.parse(json, u, now) }
                forecast = parsed
                error = null
                loadYesterday(parsed, coords)
                RadarWarmup.warm(coords.first, coords.second)
                prefs.putCache(key, now, json.toString())
                SkyWidgets.render(getApplication<Application>())
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpError) {
                error = when (e.code) {
                    400 -> "Pirate Weather didn't accept that location."
                    401, 403 -> "Pirate Weather rejected the API key. Check it in Settings."
                    429 -> "API call limit reached. Try again later."
                    else -> "Forecast server error (${e.code}). Try again shortly."
                }
            } catch (e: Exception) {
                error = "Couldn't load the forecast. Check your connection."
            } finally {
                if (token == loadToken) loading = false
            }
        }
    }

    /**
     * Yesterday's weather for the "vs yesterday" lines: one Time Machine call per place, units and day,
     * kept in the cache (only the latest day's copy is kept).
     */
    private fun loadYesterday(f: Forecast, coords: Pair<Double, Double>?) {
        val key = "yday|$selected|${f.units.code}|" + java.time.LocalDate.now(f.zone).minusDays(1)
        prefs.cache(key)?.second?.let { yesterday = Yesterday.from(it, f.units); return }
        if (coords == null || apiKey.isBlank()) return
        if (yesterdayJob?.isActive == true) {
            if (yesterdayJobKey == key) return
            yesterdayJob?.cancel()   // a different place or units: that answer is no longer wanted
        }
        val k = apiKey
        yesterdayJobKey = key
        yesterdayJob = viewModelScope.launch {
            try {
                val t = System.currentTimeMillis() / 1000 - 86_400
                val json = Net.getJson(PirateWeather.pastUrl(k, coords.first, coords.second, f.units, t)).toString()
                prefs.yesterdayKey.takeIf { it.isNotEmpty() && it != key }?.let { prefs.dropCache(it) }
                prefs.putCache(key, System.currentTimeMillis(), json)
                prefs.yesterdayKey = key
                yesterday = Yesterday.from(json, f.units)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No comparison line if yesterday can't be fetched; the forecast is unaffected.
            }
        }
    }

    private suspend fun coordinates(): Pair<Double, Double>? {
        if (selected != GPS) {
            val p = places.firstOrNull { it.id == selected } ?: return null
            return p.lat to p.lon
        }
        val ctx = getApplication<Application>()
        if (!Locate.hasPermission(ctx)) {
            needsPermission = true
            return gpsPlace?.let { it.lat to it.lon }
        }
        needsPermission = false
        val loc = Locate.current(ctx)
        if (loc == null) {
            val old = gpsPlace
            if (old != null) return old.lat to old.lon
            error = "Couldn't get your location. Make sure location is turned on, or add a place."
            return null
        }
        val name = Locate.placeName(ctx, loc.latitude, loc.longitude) ?: gpsPlace?.name ?: "Current Location"
        val p = Place(GPS, name, "", loc.latitude, loc.longitude)
        gpsPlace = p
        prefs.gpsPlace = p
        return p.lat to p.lon
    }
}
