package com.auratv.launcher.ui

import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.recyclerview.widget.RecyclerView
import com.auratv.launcher.data.AppRepository
import com.auratv.launcher.data.LauncherPrefs
import com.auratv.launcher.databinding.ItemAppCardBinding
import com.auratv.launcher.model.AppItem
import kotlin.math.abs

class AppCardAdapter(
    private val categoryId: String,
    private var apps: List<AppItem>,
    private val appRepository: AppRepository,
    private val prefs: LauncherPrefs,
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongClick: (AppItem, String, List<AppItem>) -> Unit,
    // [v1.0.4] Thêm cardScale (0.66f = 2/3 trong mục Tìm kiếm) và isGridMode để tránh chồng icon dạng lưới
    private val cardScale: Float = 1.0f,
    private val isGridMode: Boolean = false
) : RecyclerView.Adapter<AppCardAdapter.AppViewHolder>() {

    companion object {
        private val FALLBACK_PALETTES = listOf(
            intArrayOf(0xFF1E3A5F.toInt(), 0xFF0F172A.toInt()),
            intArrayOf(0xFF3B1D5E.toInt(), 0xFF160B29.toInt()),
            intArrayOf(0xFF134E4A.toInt(), 0xFF06201E.toInt()),
            intArrayOf(0xFF4C1D3D.toInt(), 0xFF1C0A17.toInt()),
            intArrayOf(0xFF3F2E1A.toInt(), 0xFF1A120A.toInt()),
            intArrayOf(0xFF1E293B.toInt(), 0xFF0B1120.toInt()),
            intArrayOf(0xFF1D3557.toInt(), 0xFF0D1B2A.toInt()),
            intArrayOf(0xFF2D3A1E.toInt(), 0xFF11180B.toInt())
        )
    }

    fun updateApps(newApps: List<AppItem>) {
        apps = newApps
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val binding = ItemAppCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AppViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(apps[position])
    }

    override fun getItemCount(): Int = apps.size

    inner class AppViewHolder(private val binding: ItemAppCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(app: AppItem) {
            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density

            // [v1.0.4] Tính kích thước thẻ & icon theo tỷ lệ cardScale (2/3 khi hiển thị trong hộp thoại Tìm kiếm)
            val (baseWidthDp, baseHeightDp) = when (prefs.cardSize) {
                LauncherPrefs.CARD_SIZE_SMALL -> 148 to 84
                LauncherPrefs.CARD_SIZE_LARGE -> 208 to 117
                else -> 176 to 99
            }
            val widthPx = (baseWidthDp * cardScale * density).toInt()
            val heightPx = (baseHeightDp * cardScale * density).toInt()

            val rootLp = binding.cardRoot.layoutParams
            rootLp.width = widthPx
            if (rootLp is ViewGroup.MarginLayoutParams) {
                val hMargin = ((if (isGridMode) 6 else 7) * density).toInt()
                val vMargin = ((if (isGridMode) 8 else 0) * density).toInt()
                rootLp.setMargins(hMargin, vMargin, hMargin, vMargin)
            }
            binding.cardRoot.layoutParams = rootLp

            val frameLp = binding.cardFrame.layoutParams
            frameLp.height = heightPx
            binding.cardFrame.layoutParams = frameLp

            // Scale fallback icon cleanly when cardScale < 1f
            val iconSizePx = (46 * cardScale * density).toInt().coerceAtLeast((26 * density).toInt())
            val iconLp = binding.ivIcon.layoutParams
            iconLp.width = iconSizePx
            iconLp.height = iconSizePx
            binding.ivIcon.layoutParams = iconLp

            val cornerPx = prefs.cardCornerRadiusDp * cardScale * density
            binding.cardFrame.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                }
            }
            binding.cardFrame.clipToOutline = true

            // App Label & Lock Badge
            binding.tvAppLabel.text = app.label
            binding.tvAppLabel.textSize = if (isGridMode) 11f else 12f
            binding.tvAppLabel.visibility = if (prefs.showAppLabels || isGridMode) View.VISIBLE else View.GONE
            binding.ivLockBadge.visibility =
                if (prefs.isAppLocked(app.packageName)) View.VISIBLE else View.GONE

            // Load Banner or Stylized Fallback Card
            val banner = appRepository.getBannerDrawable(app)
            if (banner != null) {
                binding.ivBanner.visibility = View.VISIBLE
                binding.fallbackContainer.visibility = View.GONE
                binding.ivBanner.setImageDrawable(banner)
                binding.cardFrame.background = null
            } else {
                binding.ivBanner.visibility = View.GONE
                binding.fallbackContainer.visibility = View.VISIBLE
                val icon = appRepository.getIconDrawable(app)
                binding.ivIcon.setImageDrawable(icon)
                val palette = FALLBACK_PALETTES[abs(app.packageName.hashCode()) % FALLBACK_PALETTES.size]
                val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, palette).apply {
                    cornerRadius = cornerPx
                }
                binding.fallbackContainer.background = bg
            }

            // [v1.0.4] Xử lý kiểu khung viền focus: mặc định tắt khung trên màn hình chính (chỉ dùng hiệu ứng lượn sóng + đổ bóng)
            val focusStyle = prefs.focusBorderStyle
            if (focusStyle == LauncherPrefs.FOCUS_STYLE_NONE && !isGridMode) {
                binding.vFocusBorder.visibility = View.GONE
            } else {
                val strokeDp = if (focusStyle == LauncherPrefs.FOCUS_STYLE_GLOW) 3f else 2f
                val borderColor = if (isGridMode && focusStyle == LauncherPrefs.FOCUS_STYLE_NONE) {
                    0xCCFFFFFF.toInt()
                } else {
                    prefs.getAccentColor()
                }
                binding.vFocusBorder.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = cornerPx
                    setColor(Color.TRANSPARENT)
                    setStroke((strokeDp * density).toInt(), borderColor)
                }
                binding.vFocusBorder.visibility = View.INVISIBLE
            }

            WaveFocusHelper.resetRecycledCard(binding.cardRoot)
            binding.cardFrame.elevation = 2f * density

            // [v1.0.4] Trong lưới Tìm kiếm (isGridMode) chỉ phóng nhẹ 1.07x tại chỗ thay vì lượn sóng ngang để không đè thẻ bên cạnh
            binding.cardRoot.setOnFocusChangeListener { v, hasFocus ->
                if (isGridMode) {
                    val s = if (hasFocus) 1.07f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(130).start()
                    v.z = if (hasFocus) 10f else 0f
                } else {
                    WaveFocusHelper.onCardFocusChanged(v, hasFocus, prefs.waveEffectEnabled)
                }
                binding.cardFrame.elevation = (if (hasFocus) 14f else 2f) * density
                if (focusStyle != LauncherPrefs.FOCUS_STYLE_NONE || isGridMode) {
                    binding.vFocusBorder.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                }
                binding.tvAppLabel.setTextColor(
                    if (hasFocus) Color.WHITE else 0xFFB8C4D6.toInt()
                )
            }

            binding.cardRoot.setOnClickListener {
                onAppClick(app)
            }

            binding.cardRoot.setOnLongClickListener {
                onAppLongClick(app, categoryId, apps)
                true
            }

            binding.cardRoot.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                    onAppLongClick(app, categoryId, apps)
                    true
                } else {
                    false
                }
            }
        }
    }
}
