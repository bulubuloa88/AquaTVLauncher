package com.auratv.launcher.data

import com.auratv.launcher.R
import com.auratv.launcher.model.CityOption
import com.auratv.launcher.model.WeatherData
import com.auratv.launcher.model.WeatherForecastDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class WeatherRepository(private val prefs: LauncherPrefs) {

    companion object {
        val PRESET_CITIES = listOf(
            CityOption("Hà Nội", "Việt Nam", 21.0285, 105.8542),
            CityOption("TP. Hồ Chí Minh", "Việt Nam", 10.8231, 106.6297),
            CityOption("Đà Nẵng", "Việt Nam", 16.0544, 108.2022),
            CityOption("Hải Phòng", "Việt Nam", 20.8449, 106.6881),
            CityOption("Cần Thơ", "Việt Nam", 10.0452, 105.7469),
            CityOption("Nha Trang", "Việt Nam", 12.2388, 109.1967),
            CityOption("Đà Lạt", "Việt Nam", 11.9404, 108.4583),
            CityOption("Huế", "Việt Nam", 16.4637, 107.5909),
            CityOption("Vũng Tàu", "Việt Nam", 10.3460, 107.0843),
            CityOption("Quy Nhơn", "Việt Nam", 13.7830, 109.2197)
        )

        fun weatherCodeToDescription(code: Int): String = when (code) {
            0 -> "Quang đãng"
            1 -> "Ít mây"
            2 -> "Có mây"
            3 -> "Nhiều mây"
            45, 48 -> "Sương mù"
            51, 53, 55 -> "Mưa phùn"
            56, 57 -> "Mưa phùn lạnh"
            61 -> "Mưa nhẹ"
            63 -> "Mưa vừa"
            65 -> "Mưa to"
            66, 67 -> "Mưa lạnh"
            71, 73, 75, 77 -> "Tuyết rơi"
            80, 81, 82 -> "Mưa rào"
            85, 86 -> "Mưa tuyết"
            95 -> "Giông bão"
            96, 99 -> "Giông kèm mưa đá"
            else -> "Thời tiết ổn định"
        }

        fun weatherCodeToIconRes(code: Int, isDay: Boolean = true): Int = when (code) {
            0, 1 -> if (isDay) R.drawable.ic_weather_sun else R.drawable.ic_weather_moon
            2 -> R.drawable.ic_weather_partly_cloudy
            3, 45, 48 -> R.drawable.ic_weather_cloudy
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.ic_weather_rain
            71, 73, 75, 77, 85, 86 -> R.drawable.ic_weather_snow
            95, 96, 99 -> R.drawable.ic_weather_storm
            else -> R.drawable.ic_weather_partly_cloudy
        }

        fun formatTemp(tempCelsius: Double, useCelsius: Boolean): String {
            val value = if (useCelsius) tempCelsius else (tempCelsius * 9.0 / 5.0 + 32.0)
            val unit = if (useCelsius) "°C" else "°F"
            return "${Math.round(value)}$unit"
        }
    }

    fun getCachedWeather(): WeatherData? {
        val raw = prefs.cachedWeatherJson ?: return null
        return try {
            parseCachedJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchWeather(forceAutoDetect: Boolean = false): WeatherData? = withContext(Dispatchers.IO) {
        try {
            var cityName = prefs.weatherCityName
            var lat = prefs.weatherLat
            var lon = prefs.weatherLon

            if (prefs.weatherAutoDetect || forceAutoDetect) {
                val detected = detectLocationByIp()
                if (detected != null) {
                    cityName = detected.name
                    lat = detected.latitude
                    lon = detected.longitude
                    prefs.weatherCityName = cityName
                    prefs.weatherLat = lat
                    prefs.weatherLon = lon
                }
            }

            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=5"

            val response = httpGet(url) ?: return@withContext getCachedWeather()
            val root = JSONObject(response)
            val current = root.getJSONObject("current")
            val daily = root.getJSONObject("daily")

            val dates = daily.getJSONArray("time")
            val codes = daily.getJSONArray("weather_code")
            val maxArr = daily.getJSONArray("temperature_2m_max")
            val minArr = daily.getJSONArray("temperature_2m_min")

            val forecast = mutableListOf<WeatherForecastDay>()
            for (i in 0 until dates.length()) {
                val dateStr = dates.getString(i)
                forecast.add(
                    WeatherForecastDay(
                        date = dateStr,
                        dayLabel = formatDayLabel(dateStr, i),
                        weatherCode = codes.getInt(i),
                        tempMax = maxArr.getDouble(i),
                        tempMin = minArr.getDouble(i)
                    )
                )
            }

            val data = WeatherData(
                cityName = cityName,
                temperature = current.getDouble("temperature_2m"),
                feelsLike = current.getDouble("apparent_temperature"),
                humidity = current.getInt("relative_humidity_2m"),
                windSpeedKmh = current.getDouble("wind_speed_10m"),
                weatherCode = current.getInt("weather_code"),
                isDay = current.optInt("is_day", 1) == 1,
                tempMaxToday = forecast.firstOrNull()?.tempMax ?: current.getDouble("temperature_2m"),
                tempMinToday = forecast.firstOrNull()?.tempMin ?: current.getDouble("temperature_2m"),
                updatedAtMillis = System.currentTimeMillis(),
                forecast = forecast
            )

            prefs.cachedWeatherJson = toCacheJson(data).toString()
            data
        } catch (_: Exception) {
            getCachedWeather()
        }
    }

    suspend fun searchCities(query: String): List<CityOption> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext PRESET_CITIES
        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=8&language=vi&format=json"
            val body = httpGet(url) ?: return@withContext emptyList()
            val root = JSONObject(body)
            val results = root.optJSONArray("results") ?: return@withContext emptyList()
            val list = mutableListOf<CityOption>()
            for (i in 0 until results.length()) {
                val obj = results.getJSONObject(i)
                val name = obj.optString("name", "")
                val admin1 = obj.optString("admin1", "")
                val country = obj.optString("country", "")
                val displayName = if (admin1.isNotEmpty() && admin1 != name) "$name, $admin1" else name
                list.add(
                    CityOption(
                        name = displayName,
                        country = country,
                        latitude = obj.getDouble("latitude"),
                        longitude = obj.getDouble("longitude")
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun detectLocationByIp(): CityOption? {
        return try {
            val body = httpGet("https://ipwho.is/") ?: return null
            val obj = JSONObject(body)
            if (!obj.optBoolean("success", false)) return null
            val city = obj.optString("city", "").ifEmpty { obj.optString("region", "Hà Nội") }
            val country = obj.optString("country", "")
            val lat = obj.getDouble("latitude")
            val lon = obj.getDouble("longitude")
            CityOption(city, country, lat, lon)
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AuraTVLauncher/1.0")
            }
            if (conn.responseCode in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun formatDayLabel(dateStr: String, index: Int): String {
        if (index == 0) return "Hôm nay"
        if (index == 1) return "Ngày mai"
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = sdf.parse(dateStr) ?: return dateStr
            val cal = Calendar.getInstance().apply { time = date }
            when (cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> "Thứ 2"
                Calendar.TUESDAY -> "Thứ 3"
                Calendar.WEDNESDAY -> "Thứ 4"
                Calendar.THURSDAY -> "Thứ 5"
                Calendar.FRIDAY -> "Thứ 6"
                Calendar.SATURDAY -> "Thứ 7"
                Calendar.SUNDAY -> "Chủ nhật"
                else -> dateStr
            }
        } catch (_: Exception) {
            dateStr
        }
    }

    private fun toCacheJson(data: WeatherData): JSONObject {
        val arr = JSONArray()
        for (f in data.forecast) {
            arr.put(
                JSONObject()
                    .put("date", f.date)
                    .put("dayLabel", f.dayLabel)
                    .put("code", f.weatherCode)
                    .put("max", f.tempMax)
                    .put("min", f.tempMin)
            )
        }
        return JSONObject()
            .put("cityName", data.cityName)
            .put("temp", data.temperature)
            .put("feelsLike", data.feelsLike)
            .put("humidity", data.humidity)
            .put("wind", data.windSpeedKmh)
            .put("code", data.weatherCode)
            .put("isDay", data.isDay)
            .put("maxToday", data.tempMaxToday)
            .put("minToday", data.tempMinToday)
            .put("updated", data.updatedAtMillis)
            .put("forecast", arr)
    }

    private fun parseCachedJson(obj: JSONObject): WeatherData {
        val arr = obj.optJSONArray("forecast") ?: JSONArray()
        val list = mutableListOf<WeatherForecastDay>()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            list.add(
                WeatherForecastDay(
                    date = f.getString("date"),
                    dayLabel = f.getString("dayLabel"),
                    weatherCode = f.getInt("code"),
                    tempMax = f.getDouble("max"),
                    tempMin = f.getDouble("min")
                )
            )
        }
        return WeatherData(
            cityName = obj.getString("cityName"),
            temperature = obj.getDouble("temp"),
            feelsLike = obj.getDouble("feelsLike"),
            humidity = obj.getInt("humidity"),
            windSpeedKmh = obj.getDouble("wind"),
            weatherCode = obj.getInt("code"),
            isDay = obj.optBoolean("isDay", true),
            tempMaxToday = obj.getDouble("maxToday"),
            tempMinToday = obj.getDouble("minToday"),
            updatedAtMillis = obj.getLong("updated"),
            forecast = list
        )
    }
}
