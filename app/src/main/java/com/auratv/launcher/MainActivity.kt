package com.auratv.launcher

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.auratv.launcher.data.AppRepository
import com.auratv.launcher.data.LauncherPrefs
import com.auratv.launcher.data.TvChannelRepository
import com.auratv.launcher.data.WallpaperRepository
import com.auratv.launcher.data.WeatherRepository
import com.auratv.launcher.databinding.ActivityMainBinding
import com.auratv.launcher.model.AppItem
import com.auratv.launcher.model.CityOption
import com.auratv.launcher.model.TvChannelProgram
import com.auratv.launcher.model.WeatherData
import com.auratv.launcher.ui.AppCardAdapter
import com.auratv.launcher.ui.CategoryRowAdapter
import com.auratv.launcher.ui.SettingEntry
import com.auratv.launcher.ui.SettingsAdapter
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: LauncherPrefs
    private lateinit var appRepository: AppRepository
    private lateinit var tvChannelRepository: TvChannelRepository
    private lateinit var weatherRepository: WeatherRepository
    private lateinit var wallpaperRepository: WallpaperRepository

    private lateinit var categoryAdapter: CategoryRowAdapter
    private lateinit var settingsAdapter: SettingsAdapter

    private var allApps: List<AppItem> = emptyList()
    private var allTvChannels: List<TvChannelRepository.ChannelRowInfo> = emptyList()
    // [v1.0.4] Lưu trạng thái & cờ thiếu quyền đọc kênh Android TV để hiển thị trong Cài đặt
    private var tvChannelStatus: String = "Đang kiểm tra kênh..."
    private var tvChannelPermissionDenied: Boolean = false
    private var currentWeather: WeatherData? = null
    private var settingsPage: String = "root"
    // [v1.0.5] Cờ theo dõi trạng thái đang giữ ứng dụng để di chuyển vị trí
    private var isReorderingApps: Boolean = false
    // [v1.0.6] Chống nhả phím OK (ACTION_UP) vô tình mở app ngay sau khi vừa thoát chế độ sắp xếp
    private var reorderExitCooldownUntil: Long = 0L

    // [v1.0.7] Bộ chọn file ảnh hệ thống (DocumentsUI / File Manager) để lấy hình nền từ bộ nhớ TV / USB
    private val localWallpaperPicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                lifecycleScope.launch {
                    val bmp = wallpaperRepository.saveLocalWallpaperFromUri(uri)
                    if (bmp != null) {
                        prefs.wallpaperThemeId = WallpaperRepository.THEME_LOCAL_CUSTOM
                        binding.ivWallpaper.setImageBitmap(bmp)
                        Toast.makeText(this@MainActivity, "Đã đổi hình nền từ bộ nhớ TV!", Toast.LENGTH_SHORT).show()
                        if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "wallpaper") {
                            renderSettingsPage("wallpaper")
                        }
                    } else {
                        Toast.makeText(this@MainActivity, "Không thể đọc tệp ảnh này", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

    private val handler = Handler(Looper.getMainLooper())
    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClockAndNetwork()
            handler.postDelayed(this, if (prefs.showSeconds) 1000L else 15_000L)
        }
    }
    private val weatherRefreshRunnable = object : Runnable {
        override fun run() {
            if (prefs.weatherEnabled) {
                refreshWeather(forceAutoDetect = false)
            }
            handler.postDelayed(this, 30 * 60 * 1000L)
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            appRepository.clearCaches()
            reloadApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = LauncherPrefs(this)
        appRepository = AppRepository(this, prefs)
        tvChannelRepository = TvChannelRepository(this)
        weatherRepository = WeatherRepository(prefs)
        wallpaperRepository = WallpaperRepository(this)

        setupRecyclerViews()
        setupTopBar()
        applyWallpaper()
        applyTopMargin()
        updateWeatherVisibility()

        // Show cached weather instantly, then refresh online
        weatherRepository.getCachedWeather()?.let {
            currentWeather = it
            renderWeatherTopBar(it)
        }

        reloadApps()
        reloadTvChannels()
        // [v1.0.5] Cập nhật lại trạng thái Hỗ trợ tiếp cận (ĐÃ BẬT/CHƯA BẬT) ngay khi quay lại từ Cài đặt Android
        if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "system") {
            renderSettingsPage("system")
        }
        registerPackageListener()
        // [v1.0.6] Đăng ký OnBackPressedCallback chuẩn Android 13/14 để nút Back luôn thoát chế độ sắp xếp & đóng Cài đặt
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(clockRunnable)
        handler.post(clockRunnable)

        handler.removeCallbacks(weatherRefreshRunnable)
        if (prefs.weatherEnabled) {
            handler.post(weatherRefreshRunnable)
        }
        reloadTvChannels()
        // [v1.0.5] Cập nhật lại trạng thái Hỗ trợ tiếp cận (ĐÃ BẬT/CHƯA BẬT) ngay khi quay lại từ Cài đặt Android
        if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "system") {
            renderSettingsPage("system")
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockRunnable)
        handler.removeCallbacks(weatherRefreshRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(packageReceiver)
        } catch (_: Exception) {
        }
    }

    private fun registerPackageListener() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, filter)
    }

    private fun setupRecyclerViews() {
        categoryAdapter = CategoryRowAdapter(
            appRepository = appRepository,
            channelRepository = tvChannelRepository,
            prefs = prefs,
            scope = lifecycleScope,
            onAppClick = { launchApp(it) },
            onAppLongClick = { app, catId, rowApps -> showAppContextMenu(app, catId, rowApps) },
            onProgramClick = { launchChannelProgram(it) },
            // [v1.0.5] Giữ OK trên thẻ kênh để di chuyển vị trí kênh; và xử lý di chuyển ứng dụng liên tục
            onChannelLongClick = { key, title -> showChannelContextMenu(key, title) },
            onReorderMove = { catId, newApps -> saveReorderedRow(catId, newApps) },
            onReorderFinish = { finishReorderMode() }
        )
        binding.rvCategories.layoutManager = LinearLayoutManager(this)
        binding.rvCategories.adapter = categoryAdapter
        binding.rvCategories.itemAnimator = null

        settingsAdapter = SettingsAdapter()
        binding.rvSettings.layoutManager = LinearLayoutManager(this)
        binding.rvSettings.adapter = settingsAdapter
    }

    // [v1.0.5] Bắt đầu chế độ Giữ & Di chuyển ứng dụng liên tục bằng phím ◄ ►
    private fun startReorderMode(categoryId: String, packageName: String) {
        isReorderingApps = true
        binding.tvReorderBanner.visibility = View.VISIBLE
        categoryAdapter.setReorderingState(categoryId, packageName)
    }

    // [v1.0.5] Lưu thứ tự ứng dụng ngay mỗi khi người dùng bấm ◄ hoặc ►
    private fun saveReorderedRow(categoryId: String, newApps: List<AppItem>) {
        val pkgs = newApps.map { it.packageName }
        when (categoryId) {
            LauncherPrefs.CAT_FAVORITES -> prefs.setFavorites(pkgs)
            else -> prefs.setRowOrder(categoryId, pkgs)
        }
    }

    // [v1.0.5] Thoát chế độ sắp xếp và thông báo đã lưu
    // [v1.0.6] Thêm cooldown 400ms để sự kiện nhả phím OK (ACTION_UP) không vô tình mở ứng dụng
    private fun finishReorderMode() {
        if (!isReorderingApps) return
        isReorderingApps = false
        reorderExitCooldownUntil = System.currentTimeMillis() + 400L
        binding.tvReorderBanner.visibility = View.GONE
        categoryAdapter.setReorderingState(null, null)
        refreshCategoryRows()
        Toast.makeText(this, "Đã lưu vị trí mới", Toast.LENGTH_SHORT).show()
    }

    private fun setupTopBar() {
        binding.btnSearch.setOnClickListener { showSearchAppsDialog(focusSearch = true) }
        binding.btnSettings.setOnClickListener { openSettingsDrawer("root") }
        binding.weatherWidget.setOnClickListener { showWeatherDialog() }
        binding.settingsOverlay.setOnClickListener { closeSettingsDrawer() }
        // [v1.0.6] Cho phép bấm trực tiếp vào banner để lưu & thoát chế độ sắp xếp (khi dùng chuột/air mouse)
        binding.tvReorderBanner.setOnClickListener { finishReorderMode() }
    }

    private fun applyTopMargin() {
        val density = resources.displayMetrics.density
        val topPx = (prefs.topMarginDp * density).toInt()
        val bottomPx = (40 * density).toInt()
        binding.rvCategories.setPadding(0, topPx, 0, bottomPx)
    }

    private fun reloadApps() {
        lifecycleScope.launch {
            allApps = appRepository.loadAllApps()
            refreshCategoryRows()
        }
    }

    private fun reloadTvChannels() {
        lifecycleScope.launch {
            val res = tvChannelRepository.loadAllChannels()
            allTvChannels = res.channels
            tvChannelStatus = res.statusMessage
            tvChannelPermissionDenied = res.permissionDenied
            refreshCategoryRows()
            if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "tv_channels") {
                renderSettingsPage("tv_channels")
            }
        }
    }

    // [v1.0.4] Gọi hộp thoại hệ thống xin quyền đọc kênh TV (READ_TV_LISTINGS / READ_EPG_DATA) và tải lại kênh sau khi cấp
    private fun requestTvChannelPermission() {
        val perms = arrayOf(
            TvChannelRepository.PERM_READ_TV_LISTINGS,
            TvChannelRepository.PERM_READ_EPG_DATA
        )
        ActivityCompat.requestPermissions(this, perms, 2001)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001) {
            reloadTvChannels()
        } else if (requestCode == 2002) {
            // [v1.0.7] Sau khi người dùng cấp quyền đọc bộ nhớ, tự động quét ảnh trong TV / USB
            openLocalImageScannerDialog()
        }
    }

    private fun refreshCategoryRows() {
        val appRows = appRepository.buildCategories(allApps)
        val channelRows = tvChannelRepository.toVisibleCategoryRows(allTvChannels, prefs)
        categoryAdapter.submitRows(appRows + channelRows)
    }

    private fun launchChannelProgram(program: TvChannelProgram) {
        if (program.packageName.isNotEmpty() && prefs.isAppLocked(program.packageName)) {
            verifyPinAndRun("Mở nội dung đã khóa") {
                launchChannelProgramDirect(program)
            }
            return
        }
        launchChannelProgramDirect(program)
    }

    private fun launchChannelProgramDirect(program: TvChannelProgram) {
        try {
            val intentUri = program.intentUri
            val intent = if (!intentUri.isNullOrEmpty()) {
                Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME)
            } else if (program.packageName.isNotEmpty()) {
                packageManager.getLeanbackLaunchIntentForPackage(program.packageName)
                    ?: packageManager.getLaunchIntentForPackage(program.packageName)
            } else null

            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                Toast.makeText(this, "Không thể mở nội dung này", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            if (program.packageName.isNotEmpty()) {
                val fallback = packageManager.getLeanbackLaunchIntentForPackage(program.packageName)
                    ?: packageManager.getLaunchIntentForPackage(program.packageName)
                if (fallback != null) {
                    fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        startActivity(fallback)
                        return
                    } catch (_: Exception) {
                    }
                }
            }
            Toast.makeText(this, "Không thể mở ${program.title}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchApp(app: AppItem) {
        if (prefs.isAppLocked(app.packageName)) {
            verifyPinAndRun("Mở khóa ${app.label}") {
                launchAppDirect(app)
            }
            return
        }
        launchAppDirect(app)
    }

    private fun launchAppDirect(app: AppItem) {
        try {
            app.launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(app.launchIntent)
        } catch (_: Exception) {
            Toast.makeText(this, "Không thể mở ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    // =========================================================================
    // Clock & Network Status
    // =========================================================================

    private fun updateClockAndNetwork() {
        val now = Date()
        val timePattern = when {
            prefs.use24HourClock && prefs.showSeconds -> "HH:mm:ss"
            prefs.use24HourClock -> "HH:mm"
            prefs.showSeconds -> "hh:mm:ss a"
            else -> "hh:mm a"
        }
        binding.tvClock.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)

        val cal = Calendar.getInstance()
        val dayOfWeek = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Thứ 2"
            Calendar.TUESDAY -> "Thứ 3"
            Calendar.WEDNESDAY -> "Thứ 4"
            Calendar.THURSDAY -> "Thứ 5"
            Calendar.FRIDAY -> "Thứ 6"
            Calendar.SATURDAY -> "Thứ 7"
            else -> "Chủ nhật"
        }
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(now)
        binding.tvDate.text = "$dayOfWeek, $dateStr"

        // [v1.0.5] Tự động đổi sang biểu tượng LAN (ic_ethernet) khi kết nối mạng dây thay vì Wi-Fi
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        when {
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> {
                binding.ivWifiStatus.setImageResource(R.drawable.ic_ethernet)
                binding.ivWifiStatus.alpha = 0.95f
            }
            caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                binding.ivWifiStatus.setImageResource(R.drawable.ic_wifi)
                binding.ivWifiStatus.alpha = 0.95f
            }
            caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> {
                binding.ivWifiStatus.setImageResource(R.drawable.ic_wifi)
                binding.ivWifiStatus.alpha = 0.95f
            }
            else -> {
                binding.ivWifiStatus.setImageResource(R.drawable.ic_wifi)
                binding.ivWifiStatus.alpha = 0.28f
            }
        }
    }

    // [v1.0.5] Kiểm tra xem dịch vụ Hỗ trợ tiếp cận (Accessibility) của AquaTV-Launcher đã được bật chưa
    private fun isAccessibilityServiceEnabled(): Boolean {
        return try {
            val enabled = Settings.Secure.getString(
                contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            enabled.contains("$packageName/com.auratv.launcher.service.AquaAccessibilityService") ||
                enabled.contains("$packageName/.service.AquaAccessibilityService")
        } catch (_: Exception) {
            false
        }
    }

    // =========================================================================
    // Wallpaper Engine
    // =========================================================================

    private fun applyWallpaper() {
        val theme = wallpaperRepository.getThemeById(prefs.wallpaperThemeId)
        val dimAlpha = (prefs.wallpaperDimPercent * 255) / 100
        binding.vDimOverlay.setBackgroundColor(Color.argb(dimAlpha, 0, 0, 0))

        // Immediately show gradient so startup is instant
        binding.ivWallpaper.setImageDrawable(wallpaperRepository.createGradientDrawable(theme))

        // [v1.0.7] Hỗ trợ tải hình nền Local đã lưu từ bộ nhớ TV / USB
        if (theme.id == WallpaperRepository.THEME_LOCAL_CUSTOM) {
            lifecycleScope.launch {
                val bmp = wallpaperRepository.loadLocalWallpaper()
                if (bmp != null && prefs.wallpaperThemeId == WallpaperRepository.THEME_LOCAL_CUSTOM) {
                    binding.ivWallpaper.setImageBitmap(bmp)
                }
            }
        } else if (theme.isOnlineBing) {
            lifecycleScope.launch {
                val bmp = wallpaperRepository.loadBingWallpaper(prefs.bingWallpaperIndex)
                if (bmp != null && wallpaperRepository.getThemeById(prefs.wallpaperThemeId).isOnlineBing) {
                    binding.ivWallpaper.setImageBitmap(bmp)
                }
            }
        }
    }

    // [v1.0.7] Mở trình chọn ảnh hệ thống; nếu Android TV không có trình chọn file mặc định thì tự chuyển sang trình quét ảnh tích hợp
    private fun launchLocalWallpaperPicker() {
        try {
            localWallpaperPicker.launch("image/*")
        } catch (_: Exception) {
            requestStorageAndScanLocalImages()
        }
    }

    // [v1.0.7] Xin quyền đọc ảnh (READ_MEDIA_IMAGES trên Android 13+, READ_EXTERNAL_STORAGE trên bản cũ) rồi quét bộ nhớ TV / USB
    private fun requestStorageAndScanLocalImages() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED) {
            openLocalImageScannerDialog()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(perm), 2002)
        }
    }

    // [v1.0.7] Hiển thị danh sách ảnh tìm thấy trong Pictures, Download, DCIM, Wallpapers và USB để chọn trực tiếp bằng remote TV
    private fun openLocalImageScannerDialog() {
        Toast.makeText(this, "Đang quét ảnh trong bộ nhớ TV & USB...", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val files = wallpaperRepository.scanLocalImages()
            if (files.isEmpty()) {
                Toast.makeText(
                    this@MainActivity,
                    "Không tìm thấy ảnh nào trong Pictures / Download / USB",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val labels = files.map { f ->
                val parent = f.parentFile?.name ?: ""
                if (parent.isNotEmpty()) "${f.name}  ($parent)" else f.name
            }.toTypedArray()

            AlertDialog.Builder(this@MainActivity, R.style.Theme_AuraDialog)
                .setTitle("Chọn ảnh hình nền (${files.size} ảnh)")
                .setItems(labels) { _, which ->
                    val chosen = files[which]
                    lifecycleScope.launch {
                        val bmp = wallpaperRepository.saveLocalWallpaperFromFile(chosen)
                        if (bmp != null) {
                            prefs.wallpaperThemeId = WallpaperRepository.THEME_LOCAL_CUSTOM
                            binding.ivWallpaper.setImageBitmap(bmp)
                            Toast.makeText(
                                this@MainActivity,
                                "Đã đặt hình nền: ${chosen.name}",
                                Toast.LENGTH_SHORT
                            ).show()
                            if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "wallpaper") {
                                renderSettingsPage("wallpaper")
                            }
                        } else {
                            Toast.makeText(this@MainActivity, "Không thể mở ảnh ${chosen.name}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton("Đóng", null)
                .show()
        }
    }

    // =========================================================================
    // Weather Widget & 5-Day Forecast Dialog
    // =========================================================================

    private fun updateWeatherVisibility() {
        binding.weatherWidget.visibility = if (prefs.weatherEnabled) View.VISIBLE else View.GONE
    }

    private fun refreshWeather(forceAutoDetect: Boolean) {
        lifecycleScope.launch {
            val data = weatherRepository.fetchWeather(forceAutoDetect = forceAutoDetect)
            if (data != null) {
                currentWeather = data
                renderWeatherTopBar(data)
            } else if (currentWeather == null) {
                binding.tvWeatherCity.text = prefs.weatherCityName
                binding.tvWeatherDesc.text = "Chưa có mạng"
            }
        }
    }

    private fun renderWeatherTopBar(data: WeatherData) {
        binding.ivWeatherIcon.setImageResource(
            WeatherRepository.weatherCodeToIconRes(data.weatherCode, data.isDay)
        )
        binding.tvWeatherTemp.text = WeatherRepository.formatTemp(data.temperature, prefs.weatherUseCelsius)
        binding.tvWeatherCity.text = data.cityName
        binding.tvWeatherDesc.text = WeatherRepository.weatherCodeToDescription(data.weatherCode)
    }

    private fun showWeatherDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_weather, null)
        val dialog = AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setView(view)
            .create()

        val ivIcon = view.findViewById<ImageView>(R.id.ivDlgWeatherIcon)
        val tvCity = view.findViewById<TextView>(R.id.tvDlgCity)
        val tvDesc = view.findViewById<TextView>(R.id.tvDlgDesc)
        val tvStats = view.findViewById<TextView>(R.id.tvDlgStats)
        val tvTemp = view.findViewById<TextView>(R.id.tvDlgTemp)
        val forecastContainer = view.findViewById<LinearLayout>(R.id.forecastContainer)

        fun bindData(data: WeatherData?) {
            if (data == null) {
                tvCity.text = prefs.weatherCityName
                tvTemp.text = "--"
                tvDesc.text = "Đang tải dữ liệu thời tiết..."
                tvStats.text = "Kiểm tra kết nối Internet và nhấn Làm mới"
                forecastContainer.removeAllViews()
                return
            }
            val useC = prefs.weatherUseCelsius
            ivIcon.setImageResource(WeatherRepository.weatherCodeToIconRes(data.weatherCode, data.isDay))
            tvCity.text = data.cityName
            tvTemp.text = WeatherRepository.formatTemp(data.temperature, useC)
            val desc = WeatherRepository.weatherCodeToDescription(data.weatherCode)
            val feels = WeatherRepository.formatTemp(data.feelsLike, useC)
            tvDesc.text = "$desc  •  Cảm giác như $feels"
            tvStats.text = "Độ ẩm: ${data.humidity}%  •  Gió: ${Math.round(data.windSpeedKmh)} km/h  •  Cao/Thấp: ${
                WeatherRepository.formatTemp(data.tempMaxToday, useC)
            } / ${WeatherRepository.formatTemp(data.tempMinToday, useC)}"

            forecastContainer.removeAllViews()
            for (day in data.forecast) {
                val itemView = LayoutInflater.from(this).inflate(R.layout.item_forecast_day, forecastContainer, false)
                itemView.findViewById<TextView>(R.id.tvDayLabel).text = day.dayLabel
                itemView.findViewById<ImageView>(R.id.ivDayIcon)
                    .setImageResource(WeatherRepository.weatherCodeToIconRes(day.weatherCode, true))
                val maxStr = WeatherRepository.formatTemp(day.tempMax, useC).replace("C", "").replace("F", "")
                val minStr = WeatherRepository.formatTemp(day.tempMin, useC).replace("C", "").replace("F", "")
                itemView.findViewById<TextView>(R.id.tvDayTemps).text = "$maxStr / $minStr"
                forecastContainer.addView(itemView)
            }
        }

        bindData(currentWeather)

        view.findViewById<Button>(R.id.btnWeatherRefresh).setOnClickListener {
            Toast.makeText(this, "Đang cập nhật thời tiết...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                val fresh = weatherRepository.fetchWeather(forceAutoDetect = false)
                if (fresh != null) {
                    currentWeather = fresh
                    renderWeatherTopBar(fresh)
                    bindData(fresh)
                }
            }
        }

        view.findViewById<Button>(R.id.btnWeatherUnit).setOnClickListener {
            prefs.weatherUseCelsius = !prefs.weatherUseCelsius
            currentWeather?.let {
                renderWeatherTopBar(it)
                bindData(it)
            }
        }

        view.findViewById<Button>(R.id.btnWeatherCity).setOnClickListener {
            dialog.dismiss()
            showCityPickerDialog()
        }

        view.findViewById<Button>(R.id.btnWeatherClose).setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showCityPickerDialog() {
        val options = mutableListOf<String>()
        options.add("Tự động định vị theo IP")
        options.add("Tìm thành phố bất kỳ...")
        WeatherRepository.PRESET_CITIES.forEach { options.add("${it.name} (${it.country})") }

        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Chọn thành phố thời tiết")
            .setItems(options.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        prefs.weatherAutoDetect = true
                        Toast.makeText(this, "Đang định vị tự động...", Toast.LENGTH_SHORT).show()
                        refreshWeather(forceAutoDetect = true)
                    }
                    1 -> showCustomCitySearchDialog()
                    else -> {
                        val city = WeatherRepository.PRESET_CITIES[which - 2]
                        selectCity(city)
                    }
                }
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showCustomCitySearchDialog() {
        val input = EditText(this).apply {
            hint = "Nhập tên thành phố (VD: Tokyo, Da Nang, Bien Hoa...)"
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF94A3B8.toInt())
            setPadding(40, 30, 40, 30)
        }
        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Tìm thành phố")
            .setView(input)
            .setPositiveButton("Tìm") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) {
                    lifecycleScope.launch {
                        val matches = weatherRepository.searchCities(query)
                        if (matches.isEmpty()) {
                            Toast.makeText(this@MainActivity, "Không tìm thấy \"$query\"", Toast.LENGTH_SHORT).show()
                        } else {
                            val labels = matches.map { "${it.name} (${it.country})" }.toTypedArray()
                            AlertDialog.Builder(this@MainActivity, R.style.Theme_AuraDialog)
                                .setTitle("Kết quả tìm kiếm")
                                .setItems(labels) { _, idx -> selectCity(matches[idx]) }
                                .setNegativeButton("Đóng", null)
                                .show()
                        }
                    }
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun selectCity(city: CityOption) {
        prefs.weatherAutoDetect = false
        prefs.weatherCityName = city.name
        prefs.weatherLat = city.latitude
        prefs.weatherLon = city.longitude
        Toast.makeText(this, "Đã chọn ${city.name}", Toast.LENGTH_SHORT).show()
        refreshWeather(forceAutoDetect = false)
    }

    // =========================================================================
    // Projectivy-Style App Context Menu (Long-Press OK / Menu)
    // =========================================================================

    private fun showAppContextMenu(app: AppItem, categoryId: String, rowApps: List<AppItem>) {
        val isFav = prefs.isFavorite(app.packageName)
        val isAutoStart = prefs.autoStartPackage == app.packageName
        val isLocked = prefs.isAppLocked(app.packageName)
        val customCats = prefs.getCustomCategories()

        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("Mở ứng dụng" to { launchApp(app) })
        items.add(
            (if (isLocked) "Bỏ khóa ứng dụng (cần mật khẩu)" else "Khóa ứng dụng (mật khẩu remote)") to {
                if (isLocked) {
                    verifyPinAndRun("Xác nhận bỏ khóa ${app.label}") {
                        prefs.unlockApp(app.packageName)
                        refreshCategoryRows()
                        Toast.makeText(this, "Đã bỏ khóa ${app.label}", Toast.LENGTH_SHORT).show()
                    }
                } else if (prefs.appLockCode.isEmpty()) {
                    startCreatePinFlow {
                        prefs.lockApp(app.packageName)
                        refreshCategoryRows()
                        Toast.makeText(this, "Đã khóa ${app.label}", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    prefs.lockApp(app.packageName)
                    refreshCategoryRows()
                    Toast.makeText(this, "Đã khóa ${app.label}", Toast.LENGTH_SHORT).show()
                }
            }
        )
        items.add(
            (if (isFav) "Bỏ khỏi Yêu thích" else "Thêm vào Yêu thích") to {
                val added = prefs.toggleFavorite(app.packageName)
                Toast.makeText(
                    this,
                    if (added) "Đã thêm ${app.label} vào Yêu thích" else "Đã bỏ ${app.label} khỏi Yêu thích",
                    Toast.LENGTH_SHORT
                ).show()
                refreshCategoryRows()
            }
        )
        // [v1.0.5] Thay 2 nút di chuyển từng bước bằng chế độ Giữ & Di chuyển trực tiếp bằng phím ◄ ►
        items.add("Sắp xếp vị trí (Giữ & Di chuyển ◄ ►)" to {
            startReorderMode(categoryId, app.packageName)
        })

        if (customCats.isNotEmpty()) {
            items.add("Gán vào danh mục tùy chỉnh..." to { showAssignCustomCategoryDialog(app) })
        }

        items.add(
            (if (isAutoStart) "Tắt tự động mở khi khởi động TV" else "Tự động mở khi khởi động TV") to {
                prefs.autoStartPackage = if (isAutoStart) "" else app.packageName
                Toast.makeText(
                    this,
                    if (isAutoStart) "Đã tắt tự động mở" else "Sẽ tự mở ${app.label} khi bật TV",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        items.add("Ẩn ứng dụng này" to {
            prefs.hideApp(app.packageName)
            refreshCategoryRows()
            Toast.makeText(this, "Đã ẩn ${app.label} (có thể hiện lại trong Cài đặt)", Toast.LENGTH_SHORT).show()
        })

        items.add("Thông tin ứng dụng" to {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Không mở được thông tin ứng dụng", Toast.LENGTH_SHORT).show()
            }
        })

        items.add("Gỡ cài đặt" to {
            try {
                val intent = Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.parse("package:${app.packageName}")
                }
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Không thể gỡ cài đặt ứng dụng hệ thống", Toast.LENGTH_SHORT).show()
            }
        })

        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle(app.label)
            .setItems(items.map { it.first }.toTypedArray()) { _, which ->
                items[which].second.invoke()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun showAssignCustomCategoryDialog(app: AppItem) {
        val cats = prefs.getCustomCategories()
        val labels = cats.map { (id, title) ->
            val inCat = prefs.getCustomCategoryApps(id).contains(app.packageName)
            if (inCat) "✓ $title (nhấn để bỏ)" else title
        }.toTypedArray()

        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Danh mục tùy chỉnh cho ${app.label}")
            .setItems(labels) { _, idx ->
                val (catId, title) = cats[idx]
                val inCat = prefs.getCustomCategoryApps(catId).contains(app.packageName)
                if (inCat) {
                    prefs.removeAppFromCustomCategory(catId, app.packageName)
                    Toast.makeText(this, "Đã bỏ khỏi $title", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.addAppToCustomCategory(catId, app.packageName)
                    Toast.makeText(this, "Đã thêm vào $title", Toast.LENGTH_SHORT).show()
                }
                refreshCategoryRows()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    // =========================================================================
    // Fast All Apps & Search Dialog
    // =========================================================================

    private fun showSearchAppsDialog(focusSearch: Boolean) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_app_search, null)
        val dialog = AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setView(view)
            .create()

        val etQuery = view.findViewById<EditText>(R.id.etSearchQuery)
        val rvApps = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvSearchApps)
        val btnClose = view.findViewById<Button>(R.id.btnCloseSearch)

        val gridAdapter = AppCardAdapter(
            categoryId = "all_search",
            initialApps = allApps,
            appRepository = appRepository,
            prefs = prefs,
            onAppClick = {
                dialog.dismiss()
                launchApp(it)
            },
            onAppLongClick = { app, catId, list ->
                showAppContextMenu(app, catId, list)
            },
            // [v1.0.4] Thu nhỏ thẻ trong hộp thoại Tìm kiếm về 2/3 (0.66f) và xếp lưới 4 cột để không chồng lên nhau
            cardScale = 0.66f,
            isGridMode = true
        )

        rvApps.layoutManager = GridLayoutManager(this, 4)
        rvApps.adapter = gridAdapter

        etQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                val filtered = if (q.isEmpty()) allApps else allApps.filter {
                    it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
                gridAdapter.updateApps(filtered)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()

        if (focusSearch) {
            etQuery.requestFocus()
        } else {
            rvApps.requestFocus()
        }
    }

    // =========================================================================
    // Projectivy-Style Side Settings Drawer
    // =========================================================================

    // [v1.0.5] Menu di chuyển vị trí lên/xuống hoặc ẩn/hiện một hàng Android TV Home Screen Channel
    private fun showChannelContextMenu(channelKey: String, channelTitle: String) {
        val isVisible = prefs.isTvChannelVisible(channelKey)
        val options = arrayOf(
            "Đưa kênh lên trên ↑",
            "Đưa kênh xuống dưới ↓",
            "Đưa lên đầu danh sách kênh",
            if (isVisible) "Ẩn kênh này" else "Hiện kênh này"
        )
        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle(channelTitle)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> tvChannelRepository.moveChannel(allTvChannels, prefs, channelKey, -1)
                    1 -> tvChannelRepository.moveChannel(allTvChannels, prefs, channelKey, 1)
                    2 -> tvChannelRepository.moveChannelToTop(allTvChannels, prefs, channelKey)
                    3 -> prefs.setTvChannelVisible(channelKey, !isVisible)
                }
                refreshCategoryRows()
                if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "tv_channels") {
                    renderSettingsPage("tv_channels")
                }
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun openSettingsDrawer(page: String) {
        if (isReorderingApps) finishReorderMode()
        settingsPage = page
        // [v1.0.5] Khóa focus màn hình chính và chỉ cho phép focus bên trong bảng Cài đặt
        binding.mainContent.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        binding.settingsOverlay.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        binding.settingsOverlay.visibility = View.VISIBLE
        renderSettingsPage(page)
        binding.rvSettings.post {
            binding.rvSettings.getChildAt(0)?.requestFocus()
        }
    }

    private fun closeSettingsDrawer() {
        // [v1.0.5] Khóa focus bảng Cài đặt khi ẩn và trả quyền focus về màn hình chính
        binding.settingsOverlay.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        binding.settingsOverlay.visibility = View.GONE
        binding.mainContent.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        binding.rvCategories.post {
            binding.rvCategories.requestFocus()
        }
    }

    private fun renderSettingsPage(page: String) {
        settingsPage = page
        when (page) {
            "root" -> {
                binding.tvSettingsTitle.text = "Cài đặt AquaTV-Launcher"
                binding.tvSettingsSubtitle.text = "Nhấn Back để đóng"
                settingsAdapter.submitList(
                    listOf(
                        SettingEntry(
                            id = "appearance",
                            title = "Giao diện & Thẻ ứng dụng",
                            subtitle = "Kích thước thẻ, bo góc, màu viền focus, đồng hồ",
                            badge = "›"
                        ) { renderSettingsPage("appearance") },
                        SettingEntry(
                            id = "wallpaper",
                            title = "Hình nền & Độ tối",
                            subtitle = wallpaperRepository.getThemeById(prefs.wallpaperThemeId).name,
                            badge = "›"
                        ) { renderSettingsPage("wallpaper") },
                        SettingEntry(
                            id = "weather",
                            title = "Thời tiết",
                            subtitle = if (prefs.weatherEnabled) "${prefs.weatherCityName} (${if (prefs.weatherUseCelsius) "°C" else "°F"})" else "Đang tắt",
                            badge = "›"
                        ) { renderSettingsPage("weather") },
                        SettingEntry(
                            id = "categories",
                            title = "Danh mục & Ứng dụng ẩn",
                            subtitle = "Ẩn/hiện hàng, tạo danh mục riêng, hiện lại app ẩn",
                            badge = "›"
                        ) { renderSettingsPage("categories") },
                        SettingEntry(
                            id = "tv_channels",
                            title = "Kênh Android TV (Home Channels)",
                            subtitle = if (prefs.showTvChannels) "Đang bật (${allTvChannels.size} kênh)" else "Đang tắt",
                            badge = "›"
                        ) { renderSettingsPage("tv_channels") },
                        SettingEntry(
                            id = "app_lock",
                            title = "Khóa ứng dụng (Remote PIN)",
                            subtitle = if (prefs.appLockCode.isEmpty()) "Chưa đặt mã khóa" else "Đang khóa ${prefs.getLockedApps().size} ứng dụng",
                            badge = "›"
                        ) { renderSettingsPage("app_lock") },
                        SettingEntry(
                            id = "system",
                            title = "Hệ thống & Launcher mặc định",
                            subtitle = "Đặt làm màn hình chính, Cài đặt Android, Wi-Fi",
                            badge = "›"
                        ) { renderSettingsPage("system") },
                        SettingEntry(
                            id = "reset",
                            title = "Đặt lại mặc định",
                            subtitle = "Khôi phục toàn bộ cấu hình AquaTV-Launcher"
                        ) { confirmReset() }
                    )
                )
            }

            "appearance" -> {
                binding.tvSettingsTitle.text = "Giao diện"
                binding.tvSettingsSubtitle.text = "Nhấn Back để quay lại"
                val sizeLabel = when (prefs.cardSize) {
                    LauncherPrefs.CARD_SIZE_SMALL -> "Nhỏ"
                    LauncherPrefs.CARD_SIZE_LARGE -> "Lớn"
                    else -> "Trung bình"
                }
                val accentName = LauncherPrefs.ACCENT_COLORS.getOrElse(prefs.accentColorIndex) {
                    LauncherPrefs.ACCENT_COLORS[1]
                }.first

                settingsAdapter.submitList(
                    listOf(
                        SettingEntry(
                            id = "top_margin_down",
                            title = "Đẩy dòng đầu tiên xuống ↓",
                            subtitle = "Tăng khoảng trống phía trên để ngắm hình nền",
                            badge = "${prefs.topMarginDp}dp"
                        ) {
                            prefs.topMarginDp = (prefs.topMarginDp + 24).coerceAtMost(312)
                            applyTopMargin()
                            binding.rvCategories.scrollToPosition(0)
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "top_margin_up",
                            title = "Kéo dòng đầu tiên lên ↑",
                            subtitle = "Giảm khoảng trống phía trên (tối thiểu 0dp)",
                            badge = "${prefs.topMarginDp}dp"
                        ) {
                            prefs.topMarginDp = (prefs.topMarginDp - 24).coerceAtLeast(0)
                            applyTopMargin()
                            binding.rvCategories.scrollToPosition(0)
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "wave_effect",
                            title = "Hiệu ứng lượn sóng (Wave)",
                            subtitle = "Nhấp nhô lượn sóng & căn giữa mượt khi di chuyển thẻ",
                            badge = if (prefs.waveEffectEnabled) "BẬT" else "TẮT"
                        ) {
                            prefs.waveEffectEnabled = !prefs.waveEffectEnabled
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        // [v1.0.5] Cập nhật 4 kiểu hiệu ứng viền quanh thẻ ứng dụng & thẻ Home Screen Channels
                        SettingEntry(
                            id = "focus_style",
                            title = "Hiệu ứng viền quanh thẻ",
                            subtitle = "Áp dụng cho cả thẻ Ứng dụng và thẻ Home Screen Channels",
                            badge = when (prefs.focusBorderStyle) {
                                LauncherPrefs.FOCUS_STYLE_SUBTLE -> "Viền mỏng"
                                LauncherPrefs.FOCUS_STYLE_PULSE -> "Phát sáng"
                                LauncherPrefs.FOCUS_STYLE_AURORA -> "Cầu vồng RGB"
                                else -> "Tắt viền"
                            }
                        ) {
                            prefs.focusBorderStyle = (prefs.focusBorderStyle + 1) % 4
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "card_size",
                            title = "Kích thước thẻ ứng dụng",
                            subtitle = "Thay đổi độ lớn của banner ứng dụng",
                            badge = sizeLabel
                        ) {
                            prefs.cardSize = (prefs.cardSize + 1) % 3
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "corner",
                            title = "Bo góc thẻ ứng dụng",
                            subtitle = "Độ cong góc thẻ (dp)",
                            badge = "${prefs.cardCornerRadiusDp}dp"
                        ) {
                            prefs.cardCornerRadiusDp = when (prefs.cardCornerRadiusDp) {
                                6 -> 14
                                14 -> 22
                                else -> 6
                            }
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "accent",
                            title = "Màu viền khi chọn (Focus)",
                            subtitle = accentName,
                            badge = "Đổi"
                        ) {
                            prefs.accentColorIndex = (prefs.accentColorIndex + 1) % LauncherPrefs.ACCENT_COLORS.size
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "cat_titles",
                            title = "Hiển thị tiêu đề danh mục",
                            subtitle = "Hiện/ẩn chữ \"Ứng dụng TV\", \"Ứng dụng cài ngoài\"...",
                            badge = if (prefs.showCategoryTitles) "BẬT" else "TẮT"
                        ) {
                            prefs.showCategoryTitles = !prefs.showCategoryTitles
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "labels",
                            title = "Hiển thị tên ứng dụng",
                            subtitle = "Hiện tên phía dưới mỗi thẻ",
                            badge = if (prefs.showAppLabels) "BẬT" else "TẮT"
                        ) {
                            prefs.showAppLabels = !prefs.showAppLabels
                            refreshCategoryRows()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "clock24",
                            title = "Định dạng đồng hồ 24 giờ",
                            subtitle = "Tắt để dùng 12 giờ (AM/PM)",
                            badge = if (prefs.use24HourClock) "24H" else "12H"
                        ) {
                            prefs.use24HourClock = !prefs.use24HourClock
                            updateClockAndNetwork()
                            renderSettingsPage("appearance")
                        },
                        SettingEntry(
                            id = "seconds",
                            title = "Hiển thị giây trên đồng hồ",
                            subtitle = "Ví dụ: 14:35:08",
                            badge = if (prefs.showSeconds) "BẬT" else "TẮT"
                        ) {
                            prefs.showSeconds = !prefs.showSeconds
                            updateClockAndNetwork()
                            renderSettingsPage("appearance")
                        }
                    )
                )
            }

            "wallpaper" -> {
                binding.tvSettingsTitle.text = "Hình nền"
                binding.tvSettingsSubtitle.text = "Chọn ảnh trong TV/USB, ảnh Bing HD hoặc nền Gradient"
                val entries = mutableListOf<SettingEntry>()
                // [v1.0.7] 2 nút chọn ảnh hình nền cục bộ: dùng File Manager hệ thống hoặc quét trực tiếp Pictures/Download/USB
                entries.add(
                    SettingEntry(
                        id = "wp_pick_local",
                        title = "Chọn ảnh từ bộ nhớ TV (File Manager)",
                        subtitle = "Mở trình chọn tệp của TV để chọn ảnh bất kỳ",
                        badge = "Chọn"
                    ) { launchLocalWallpaperPicker() }
                )
                entries.add(
                    SettingEntry(
                        id = "wp_scan_local",
                        title = "Quét ảnh có sẵn trong TV / USB",
                        subtitle = "Tự tìm ảnh trong Pictures, Download, DCIM và ổ USB",
                        badge = "Quét"
                    ) { requestStorageAndScanLocalImages() }
                )
                entries.add(
                    SettingEntry(
                        id = "dim",
                        title = "Độ tối phủ nền (Dim)",
                        subtitle = "Giúp chữ và icon nổi bật hơn",
                        badge = "${prefs.wallpaperDimPercent}%"
                    ) {
                        prefs.wallpaperDimPercent = (prefs.wallpaperDimPercent + 15) % 90
                        applyWallpaper()
                        renderSettingsPage("wallpaper")
                    }
                )
                if (prefs.wallpaperThemeId == "bing_daily") {
                    entries.add(
                        SettingEntry(
                            id = "bing_next",
                            title = "Đổi sang ảnh Bing khác",
                            subtitle = "Chuyển giữa 8 ảnh phong cảnh HD gần nhất",
                            badge = "#${(prefs.bingWallpaperIndex % 8) + 1}"
                        ) {
                            prefs.bingWallpaperIndex = (prefs.bingWallpaperIndex + 1) % 8
                            applyWallpaper()
                            renderSettingsPage("wallpaper")
                        }
                    )
                }
                for (theme in WallpaperRepository.THEMES) {
                    val selected = prefs.wallpaperThemeId == theme.id
                    val sub = when {
                        theme.id == WallpaperRepository.THEME_LOCAL_CUSTOM ->
                            if (wallpaperRepository.hasLocalWallpaper()) "Đã lưu ảnh từ TV/USB (nhấn để dùng lại)" else "Chưa chọn ảnh (nhấn để chọn từ TV/USB)"
                        theme.isOnlineBing -> "Tải ảnh 1080p miễn phí từ Bing"
                        else -> "Nền gradient nhẹ, siêu mượt"
                    }
                    entries.add(
                        SettingEntry(
                            id = "wp_${theme.id}",
                            title = theme.name,
                            subtitle = sub,
                            badge = if (selected) "ĐANG DÙNG" else ""
                        ) {
                            if (theme.id == WallpaperRepository.THEME_LOCAL_CUSTOM && !wallpaperRepository.hasLocalWallpaper()) {
                                requestStorageAndScanLocalImages()
                            } else {
                                prefs.wallpaperThemeId = theme.id
                                applyWallpaper()
                                renderSettingsPage("wallpaper")
                            }
                        }
                    )
                }
                settingsAdapter.submitList(entries)
            }

            "weather" -> {
                binding.tvSettingsTitle.text = "Thời tiết"
                binding.tvSettingsSubtitle.text = "Nguồn dữ liệu: Open-Meteo (miễn phí)"
                settingsAdapter.submitList(
                    listOf(
                        SettingEntry(
                            id = "w_enable",
                            title = "Hiển thị thời tiết trên thanh trên",
                            subtitle = "Hiện nhiệt độ, biểu tượng và tên thành phố",
                            badge = if (prefs.weatherEnabled) "BẬT" else "TẮT"
                        ) {
                            prefs.weatherEnabled = !prefs.weatherEnabled
                            updateWeatherVisibility()
                            if (prefs.weatherEnabled) refreshWeather(false)
                            renderSettingsPage("weather")
                        },
                        SettingEntry(
                            id = "w_city",
                            title = "Thành phố hiện tại",
                            subtitle = prefs.weatherCityName,
                            badge = "Đổi"
                        ) { showCityPickerDialog() },
                        SettingEntry(
                            id = "w_auto",
                            title = "Tự động định vị theo IP",
                            subtitle = "Tự nhận diện thành phố khi có Internet",
                            badge = if (prefs.weatherAutoDetect) "BẬT" else "TẮT"
                        ) {
                            prefs.weatherAutoDetect = !prefs.weatherAutoDetect
                            if (prefs.weatherAutoDetect) refreshWeather(true)
                            renderSettingsPage("weather")
                        },
                        SettingEntry(
                            id = "w_unit",
                            title = "Đơn vị nhiệt độ",
                            subtitle = "Độ C (Celsius) hoặc Độ F (Fahrenheit)",
                            badge = if (prefs.weatherUseCelsius) "°C" else "°F"
                        ) {
                            prefs.weatherUseCelsius = !prefs.weatherUseCelsius
                            currentWeather?.let { renderWeatherTopBar(it) }
                            renderSettingsPage("weather")
                        },
                        SettingEntry(
                            id = "w_refresh",
                            title = "Cập nhật thời tiết ngay",
                            subtitle = "Lấy dữ liệu mới nhất từ máy chủ"
                        ) {
                            Toast.makeText(this, "Đang cập nhật thời tiết...", Toast.LENGTH_SHORT).show()
                            refreshWeather(false)
                        },
                        SettingEntry(
                            id = "w_forecast",
                            title = "Xem dự báo 5 ngày",
                            subtitle = "Mở bảng chi tiết nhiệt độ, độ ẩm, gió"
                        ) {
                            closeSettingsDrawer()
                            showWeatherDialog()
                        }
                    )
                )
            }

            "categories" -> {
                binding.tvSettingsTitle.text = "Danh mục & Ứng dụng"
                binding.tvSettingsSubtitle.text = "Quản lý hàng hiển thị và ứng dụng ẩn"
                val entries = mutableListOf<SettingEntry>()
                val builtins = listOf(
                    LauncherPrefs.CAT_FAVORITES to "Hàng Yêu thích",
                    LauncherPrefs.CAT_TV_APPS to "Hàng Ứng dụng TV",
                    LauncherPrefs.CAT_GAMES to "Hàng Trò chơi",
                    LauncherPrefs.CAT_MOBILE_APPS to "Hàng Ứng dụng cài ngoài"
                )
                for ((catId, label) in builtins) {
                    val vis = prefs.isCategoryVisible(catId)
                    entries.add(
                        SettingEntry(
                            id = "vis_$catId",
                            title = label,
                            subtitle = "Bật/tắt hiển thị trên màn hình chính",
                            badge = if (vis) "HIỆN" else "ẨN"
                        ) {
                            prefs.setCategoryVisible(catId, !vis)
                            refreshCategoryRows()
                            renderSettingsPage("categories")
                        }
                    )
                }

                entries.add(
                    SettingEntry(
                        id = "add_custom_cat",
                        title = "+ Tạo danh mục tùy chỉnh",
                        subtitle = "Ví dụ: Phim, Thể thao, Trẻ em..."
                    ) { showCreateCategoryDialog() }
                )

                for ((catId, title) in prefs.getCustomCategories()) {
                    entries.add(
                        SettingEntry(
                            id = "del_$catId",
                            title = "Xóa danh mục: $title",
                            subtitle = "Gồm ${prefs.getCustomCategoryApps(catId).size} ứng dụng",
                            badge = "XÓA"
                        ) {
                            prefs.removeCustomCategory(catId)
                            refreshCategoryRows()
                            renderSettingsPage("categories")
                        }
                    )
                }

                val hiddenCount = prefs.getHiddenApps().size
                entries.add(
                    SettingEntry(
                        id = "unhide_apps",
                        title = "Quản lý ứng dụng đang ẩn",
                        subtitle = "Hiện có $hiddenCount ứng dụng bị ẩn",
                        badge = if (hiddenCount > 0) "$hiddenCount" else "Trống"
                    ) { showHiddenAppsDialog() }
                )

                settingsAdapter.submitList(entries)
            }

            "tv_channels" -> {
                binding.tvSettingsTitle.text = "Kênh Android TV"
                binding.tvSettingsSubtitle.text = tvChannelStatus
                val entries = mutableListOf<SettingEntry>()
                entries.add(
                    SettingEntry(
                        id = "ch_master",
                        title = "Hiển thị Android TV Channels",
                        subtitle = "Hiển thị hàng đề xuất từ YouTube, Netflix, SmartTube...",
                        badge = if (prefs.showTvChannels) "BẬT" else "TẮT"
                    ) {
                        prefs.showTvChannels = !prefs.showTvChannels
                        refreshCategoryRows()
                        renderSettingsPage("tv_channels")
                    }
                )
                // [v1.0.4] Thêm nút cấp quyền đọc kênh Android TV + hướng dẫn đặt Launcher mặc định / lệnh ADB nếu ROM khóa
                entries.add(
                    SettingEntry(
                        id = "ch_grant",
                        title = "Cấp quyền đọc kênh Android TV",
                        subtitle = "Yêu cầu quyền hệ thống & hướng dẫn mở quyền trên Android TV",
                        badge = if (tvChannelPermissionDenied) "CẦN CẤP" else "Kiểm tra"
                    ) {
                        requestTvChannelPermission()
                        if (tvChannelPermissionDenied) {
                            AlertDialog.Builder(this, R.style.Theme_AuraDialog)
                                .setTitle("Cách cấp quyền Kênh Android TV")
                                .setMessage(
                                    "Trên Android TV, Google giới hạn quyền đọc Home Screen Channels cho Launcher hệ thống.\n\n" +
                                        "Cách 1: Vào Cài đặt -> Hệ thống -> Đặt AquaTV-Launcher làm Launcher mặc định.\n\n" +
                                        "Cách 2 (nếu TV không hiện hộp thoại cấp quyền): chạy lệnh ADB trên máy tính:\n" +
                                        "adb shell pm grant com.aquatv.launcher com.android.providers.tv.permission.READ_EPG_DATA"
                                )
                                .setPositiveButton("Mở Cài đặt quyền ứng dụng") { _, _ ->
                                    try {
                                        startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:$packageName")
                                            }
                                        )
                                    } catch (_: Exception) {
                                    }
                                }
                                .setNegativeButton("Đóng", null)
                                .show()
                        }
                    }
                )
                entries.add(
                    SettingEntry(
                        id = "ch_refresh",
                        title = "Quét lại danh sách kênh",
                        subtitle = "Cập nhật nội dung mới từ các ứng dụng TV"
                    ) {
                        Toast.makeText(this, "Đang quét kênh Android TV...", Toast.LENGTH_SHORT).show()
                        reloadTvChannels()
        // [v1.0.5] Cập nhật lại trạng thái Hỗ trợ tiếp cận (ĐÃ BẬT/CHƯA BẬT) ngay khi quay lại từ Cài đặt Android
        if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "system") {
            renderSettingsPage("system")
        }
                    }
                )
                if (allTvChannels.isEmpty()) {
                    entries.add(
                        SettingEntry(
                            id = "ch_empty",
                            title = "Trạng thái kênh",
                            subtitle = tvChannelStatus
                        ) {}
                    )
                } else {
                    // [v1.0.5] Hiển thị danh sách kênh theo đúng thứ tự người dùng đã sắp xếp; nhấn vào để di chuyển lên/xuống hoặc ẩn/hiện
                    val sortedChannels = tvChannelRepository.sortChannelsByPrefs(allTvChannels, prefs)
                    for ((index, ch) in sortedChannels.withIndex()) {
                        val vis = prefs.isTvChannelVisible(ch.key)
                        entries.add(
                            SettingEntry(
                                id = "ch_item_${ch.key}",
                                title = "#${index + 1}  ${ch.title}",
                                subtitle = "${ch.programs.size} mục  •  Nhấn để đổi vị trí hoặc ẩn/hiện",
                                badge = if (vis) "HIỆN" else "ẨN"
                            ) {
                                showChannelContextMenu(ch.key, ch.title)
                            }
                        )
                    }
                }
                settingsAdapter.submitList(entries)
            }

            "app_lock" -> {
                binding.tvSettingsTitle.text = "Khóa ứng dụng"
                binding.tvSettingsSubtitle.text = "Khóa mở app bằng phím điều hướng (↑↓←→) hoặc số (0-9)"
                val hasPin = prefs.appLockCode.isNotEmpty()
                val lockedCount = prefs.getLockedApps().size
                val entries = mutableListOf<SettingEntry>()

                entries.add(
                    SettingEntry(
                        id = "pin_set",
                        title = if (hasPin) "Đổi mã khóa remote" else "Tạo mã khóa 4 phím",
                        subtitle = "Dùng phím điều hướng ↑ ↓ ← → hoặc số 0-9 trên remote",
                        badge = if (hasPin) "ĐÃ ĐẶT" else "CHƯA CÓ"
                    ) {
                        if (hasPin) {
                            verifyPinAndRun("Nhập mã khóa hiện tại") {
                                startCreatePinFlow { renderSettingsPage("app_lock") }
                            }
                        } else {
                            startCreatePinFlow { renderSettingsPage("app_lock") }
                        }
                    }
                )

                entries.add(
                    SettingEntry(
                        id = "pin_manage_apps",
                        title = "Chọn ứng dụng cần khóa",
                        subtitle = if (lockedCount > 0) "Đang khóa $lockedCount ứng dụng" else "Chưa khóa ứng dụng nào",
                        badge = "$lockedCount"
                    ) {
                        if (!hasPin) {
                            startCreatePinFlow { showManageLockedAppsDialog() }
                        } else {
                            verifyPinAndRun("Xác nhận để quản lý ứng dụng khóa") {
                                showManageLockedAppsDialog()
                            }
                        }
                    }
                )

                if (hasPin) {
                    entries.add(
                        SettingEntry(
                            id = "pin_clear",
                            title = "Xóa mã khóa & mở khóa tất cả",
                            subtitle = "Tắt tính năng khóa ứng dụng"
                        ) {
                            verifyPinAndRun("Nhập mã để tắt khóa ứng dụng") {
                                prefs.clearAppLock()
                                refreshCategoryRows()
                                renderSettingsPage("app_lock")
                                Toast.makeText(this, "Đã tắt khóa ứng dụng", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                settingsAdapter.submitList(entries)
            }

            "system" -> {
                binding.tvSettingsTitle.text = "Hệ thống"
                binding.tvSettingsSubtitle.text = "Lối tắt cài đặt Android TV & Hỗ trợ tiếp cận"
                val accEnabled = isAccessibilityServiceEnabled()
                settingsAdapter.submitList(
                    listOf(
                        // [v1.0.5] Bật Hỗ trợ tiếp cận (Accessibility) để bắt nút Home và chặn quay về launcher gốc
                        SettingEntry(
                            id = "accessibility_service",
                            title = "Bật Hỗ trợ tiếp cận (Accessibility)",
                            subtitle = "Bật dịch vụ AquaTV-Launcher để không bị văng về launcher gốc",
                            badge = if (accEnabled) "ĐÃ BẬT" else "CHƯA BẬT"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } catch (_: Exception) {
                                try {
                                    startActivity(Intent(Settings.ACTION_SETTINGS))
                                } catch (_: Exception) {
                                }
                            }
                        },
                        // [v1.0.5] Công tắc bật/tắt ghi đè nút Home khi dịch vụ Hỗ trợ tiếp cận đang chạy
                        SettingEntry(
                            id = "override_launcher",
                            title = "Ghi đè Launcher gốc (Bắt nút Home)",
                            subtitle = "Tự quay lại AquaTV-Launcher khi bấm Home trên remote",
                            badge = if (prefs.overrideDefaultLauncher) "BẬT" else "TẮT"
                        ) {
                            prefs.overrideDefaultLauncher = !prefs.overrideDefaultLauncher
                            renderSettingsPage("system")
                        },
                        SettingEntry(
                            id = "default_home",
                            title = "Đặt AquaTV-Launcher làm Launcher mặc định",
                            subtitle = "Mở phần chọn Màn hình chính của Android"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                            } catch (_: Exception) {
                                try {
                                    startActivity(Intent(Settings.ACTION_SETTINGS))
                                } catch (_: Exception) {
                                }
                            }
                        },
                        SettingEntry(
                            id = "android_settings",
                            title = "Cài đặt hệ thống Android TV",
                            subtitle = "Mở cài đặt gốc của TV Box / Smart TV"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        SettingEntry(
                            id = "wifi_settings",
                            title = "Cài đặt Mạng & Wi-Fi",
                            subtitle = "Kết nối Wi-Fi hoặc mạng LAN"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                            } catch (_: Exception) {
                                startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        },
                        SettingEntry(
                            id = "display_settings",
                            title = "Cài đặt Hiển thị / Độ phân giải",
                            subtitle = "Chỉnh độ phân giải, HDR, tỷ lệ màn hình"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                            } catch (_: Exception) {
                                startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        },
                        SettingEntry(
                            id = "apps_settings",
                            title = "Quản lý Ứng dụng hệ thống",
                            subtitle = "Xóa cache, buộc dừng, gỡ cài đặt"
                        ) {
                            try {
                                startActivity(Intent(Settings.ACTION_APPLICATION_SETTINGS))
                            } catch (_: Exception) {
                                startActivity(Intent(Settings.ACTION_SETTINGS))
                            }
                        }
                    )
                )
            }
        }
    }

    private fun showCreateCategoryDialog() {
        val input = EditText(this).apply {
            hint = "Tên danh mục mới (VD: Phim ảnh)"
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF94A3B8.toInt())
            setPadding(40, 30, 40, 30)
        }
        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Tạo danh mục mới")
            .setView(input)
            .setPositiveButton("Tạo") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    prefs.addCustomCategory(name)
                    Toast.makeText(
                        this,
                        "Đã tạo \"$name\". Giữ OK trên ứng dụng bất kỳ để thêm vào danh mục này.",
                        Toast.LENGTH_LONG
                    ).show()
                    renderSettingsPage("categories")
                }
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    // =========================================================================
    // Remote D-Pad / Number Key App Lock (Parental Control)
    // =========================================================================

    private fun verifyPinAndRun(title: String, onSuccess: () -> Unit) {
        showRemotePinDialog(
            title = title,
            subtitle = "Bấm 4 phím điều hướng (↑ ↓ ← →) hoặc số (0-9) trên remote",
            showSymbols = false
        ) { entered, showError ->
            if (entered == prefs.appLockCode) {
                onSuccess()
                true
            } else {
                showError("Mã khóa không đúng, vui lòng thử lại!")
                false
            }
        }
    }

    private fun startCreatePinFlow(onCreated: () -> Unit) {
        showRemotePinDialog(
            title = "Tạo mã khóa mới (4 phím)",
            subtitle = "Bấm 4 phím điều hướng (↑ ↓ ← →) hoặc số (0-9) trên remote",
            showSymbols = true
        ) { firstCode, _ ->
            showRemotePinDialog(
                title = "Nhập lại để xác nhận",
                subtitle = "Bấm lại đúng 4 phím vừa chọn",
                showSymbols = true
            ) { confirmCode, showError ->
                if (confirmCode == firstCode) {
                    prefs.appLockCode = firstCode
                    Toast.makeText(this, "Đã lưu mã khóa ứng dụng!", Toast.LENGTH_SHORT).show()
                    onCreated()
                    true
                } else {
                    showError("Mã xác nhận không khớp, hãy nhập lại!")
                    false
                }
            }
            true
        }
    }

    private fun showRemotePinDialog(
        title: String,
        subtitle: String,
        showSymbols: Boolean,
        onComplete: (code: String, showError: (String) -> Unit) -> Boolean
    ) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_pin_lock, null)
        val dialog = AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setView(view)
            .create()

        val tvTitle = view.findViewById<TextView>(R.id.tvPinTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvPinSubtitle)
        val tvError = view.findViewById<TextView>(R.id.tvPinError)
        val slots = listOf(
            view.findViewById<TextView>(R.id.tvSlot1),
            view.findViewById<TextView>(R.id.tvSlot2),
            view.findViewById<TextView>(R.id.tvSlot3),
            view.findViewById<TextView>(R.id.tvSlot4)
        )

        tvTitle.text = title
        tvSubtitle.text = subtitle

        val enteredKeys = mutableListOf<String>()

        fun keyToDisplay(k: String): String = when (k) {
            "U" -> "↑"
            "D" -> "↓"
            "L" -> "←"
            "R" -> "→"
            else -> k
        }

        fun updateSlots() {
            for (i in 0 until 4) {
                if (i < enteredKeys.size) {
                    slots[i].text = if (showSymbols) keyToDisplay(enteredKeys[i]) else "★"
                    slots[i].setTextColor(0xFF38BDF8.toInt())
                } else {
                    slots[i].text = "•"
                    slots[i].setTextColor(0xFF7C8CA4.toInt())
                }
            }
        }

        fun pushKey(token: String) {
            if (enteredKeys.size >= 4) return
            tvError.visibility = View.INVISIBLE
            enteredKeys.add(token)
            updateSlots()
            if (enteredKeys.size == 4) {
                val code = enteredKeys.joinToString(",")
                handler.postDelayed({
                    val accepted = onComplete(code) { errMsg ->
                        tvError.text = errMsg
                        tvError.visibility = View.VISIBLE
                        enteredKeys.clear()
                        updateSlots()
                    }
                    if (accepted && dialog.isShowing) {
                        dialog.dismiss()
                    }
                }, 140L)
            }
        }

        view.findViewById<Button>(R.id.btnKeyUp).setOnClickListener { pushKey("U") }
        view.findViewById<Button>(R.id.btnKeyDown).setOnClickListener { pushKey("D") }
        view.findViewById<Button>(R.id.btnKeyLeft).setOnClickListener { pushKey("L") }
        view.findViewById<Button>(R.id.btnKeyRight).setOnClickListener { pushKey("R") }
        view.findViewById<Button>(R.id.btnPinClear).setOnClickListener {
            enteredKeys.clear()
            tvError.visibility = View.INVISIBLE
            updateSlots()
        }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { pushKey("U"); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { pushKey("D"); true }
                KeyEvent.KEYCODE_DPAD_LEFT -> { pushKey("L"); true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { pushKey("R"); true }
                KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> { pushKey("0"); true }
                KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> { pushKey("1"); true }
                KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> { pushKey("2"); true }
                KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> { pushKey("3"); true }
                KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> { pushKey("4"); true }
                KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> { pushKey("5"); true }
                KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> { pushKey("6"); true }
                KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> { pushKey("7"); true }
                KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> { pushKey("8"); true }
                KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> { pushKey("9"); true }
                KeyEvent.KEYCODE_DEL -> {
                    if (enteredKeys.isNotEmpty()) {
                        enteredKeys.removeAt(enteredKeys.lastIndex)
                        updateSlots()
                    }
                    true
                }
                KeyEvent.KEYCODE_BACK -> {
                    dialog.dismiss()
                    true
                }
                else -> false
            }
        }

        updateSlots()
        dialog.show()
    }

    private fun showManageLockedAppsDialog() {
        val sortedApps = allApps.sortedBy { it.label.lowercase() }
        val lockedSet = prefs.getLockedApps()
        val labels = sortedApps.map { it.label }.toTypedArray()
        val checked = BooleanArray(sortedApps.size) { lockedSet.contains(sortedApps[it].packageName) }

        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Chọn ứng dụng cần khóa")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = sortedApps[which].packageName
                if (isChecked) lockedSet.add(pkg) else lockedSet.remove(pkg)
            }
            .setPositiveButton("Lưu") { _, _ ->
                prefs.setLockedApps(lockedSet)
                refreshCategoryRows()
                renderSettingsPage("app_lock")
                Toast.makeText(this, "Đang khóa ${lockedSet.size} ứng dụng", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun showHiddenAppsDialog() {
        val hiddenPkgs = prefs.getHiddenApps().toList()
        if (hiddenPkgs.isEmpty()) {
            Toast.makeText(this, "Không có ứng dụng nào đang bị ẩn", Toast.LENGTH_SHORT).show()
            return
        }
        val appMap = allApps.associateBy { it.packageName }
        val labels = hiddenPkgs.map { pkg -> appMap[pkg]?.label ?: pkg }.toTypedArray()

        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Nhấn để hiện lại ứng dụng")
            .setItems(labels) { _, idx ->
                val pkg = hiddenPkgs[idx]
                prefs.unhideApp(pkg)
                refreshCategoryRows()
                renderSettingsPage("categories")
                Toast.makeText(this, "Đã hiện lại ${labels[idx]}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this, R.style.Theme_AuraDialog)
            .setTitle("Đặt lại mặc định?")
            .setMessage("Toàn bộ danh mục yêu thích, ứng dụng ẩn, hình nền và tùy chọn sẽ trở về ban đầu.")
            .setPositiveButton("Đặt lại") { _, _ ->
                prefs.resetAll()
                applyWallpaper()
                applyTopMargin()
                updateWeatherVisibility()
                updateClockAndNetwork()
                refreshCategoryRows()
                refreshWeather(true)
                reloadTvChannels()
        // [v1.0.5] Cập nhật lại trạng thái Hỗ trợ tiếp cận (ĐÃ BẬT/CHƯA BẬT) ngay khi quay lại từ Cài đặt Android
        if (binding.settingsOverlay.visibility == View.VISIBLE && settingsPage == "system") {
            renderSettingsPage("system")
        }
                closeSettingsDrawer()
                Toast.makeText(this, "Đã đặt lại AquaTV-Launcher", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    // =========================================================================
    // D-Pad & Back Key Handling
    // =========================================================================

    // [v1.0.6] Chặn và xử lý trực tiếp nút OK / Enter / Back ở cấp Activity khi đang Giữ & Di chuyển ứng dụng
    // đảm bảo thoát chế độ sắp xếp 100% trên mọi loại remote Android TV
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        val isConfirmKey = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_ENTER ||
            keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER ||
            keyCode == KeyEvent.KEYCODE_BUTTON_A
        val isBackKey = keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE

        if (isReorderingApps) {
            if (isConfirmKey || isBackKey) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    finishReorderMode()
                }
                return true
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                return true
            }
        } else if (System.currentTimeMillis() < reorderExitCooldownUntil && (isConfirmKey || isBackKey)) {
            // Chặn sự kiện ACTION_UP ngay sau khi vừa bấm OK/Back thoát chế độ sắp xếp
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // [v1.0.6] Tách logic xử lý nút Back dùng chung cho cả OnBackPressedDispatcher (Android 13/14+) và bản cũ
    private fun handleBackNavigation() {
        if (isReorderingApps) {
            finishReorderMode()
            return
        }
        if (binding.settingsOverlay.visibility == View.VISIBLE) {
            if (settingsPage != "root") {
                renderSettingsPage("root")
                binding.rvSettings.post { binding.rvSettings.getChildAt(0)?.requestFocus() }
            } else {
                closeSettingsDrawer()
            }
            return
        }
        // On a TV Home Launcher, pressing Back on the home screen should not exit the launcher.
        // Instead, scroll smoothly back to top row.
        binding.rvCategories.smoothScrollToPosition(0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        handleBackNavigation()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU && binding.settingsOverlay.visibility != View.VISIBLE) {
            openSettingsDrawer("root")
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
