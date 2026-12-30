package com.auratv.launcher.model

import android.content.Intent

data class AppItem(
    val packageName: String,
    val activityName: String,
    val label: String,
    val isTvApp: Boolean,
    val isGame: Boolean,
    val hasBanner: Boolean,
    val launchIntent: Intent
)

data class CategoryRow(
    val id: String,
    val title: String,
    val apps: List<AppItem> = emptyList(),
    val isCustom: Boolean = false,
    val channelPrograms: List<TvChannelProgram> = emptyList(),
    val isTvChannel: Boolean = false
)

data class TvChannelProgram(
    val id: Long,
    val channelId: Long,
    val packageName: String,
    val title: String,
    val description: String,
    val posterUri: String?,
    val intentUri: String?
)

data class WeatherForecastDay(
    val date: String,
    val dayLabel: String,
    val weatherCode: Int,
    val tempMax: Double,
    val tempMin: Double
)

data class WeatherData(
    val cityName: String,
    val temperature: Double,
    val feelsLike: Double,
    val humidity: Int,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val tempMaxToday: Double,
    val tempMinToday: Double,
    val updatedAtMillis: Long,
    val forecast: List<WeatherForecastDay>
)

data class CityOption(
    val name: String,
    val country: String,
    val latitude: Double,
    val longitude: Double
)

data class WallpaperTheme(
    val id: String,
    val name: String,
    val startColor: Int,
    val centerColor: Int,
    val endColor: Int,
    val isOnlineBing: Boolean = false
)
