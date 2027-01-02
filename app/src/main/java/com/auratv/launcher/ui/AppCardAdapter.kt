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
    initialApps: List<AppItem>,
    private val appRepository: AppRepository,
    private val prefs: LauncherPrefs,
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongClick: (AppItem, String, List<AppItem>) -> Unit,
    // [v1.0.4] Thêm cardScale (0.66f = 2/3 trong mục Tìm kiếm) và isGridMode để tránh chồng icon dạng lưới
    private val cardScale: Float = 1.0f,
    private val isGridMode: Boolean = false,
    // [v1.0.5] Hỗ trợ chế độ Giữ & Di chuyển ứng dụng liên tục bằng phím ◄ ►
    private val reorderingCategoryId: String? = null,
    private val reorderingPackageName: String? = null,
    private val onReorderMove: ((String, List<AppItem>) -> Unit)? = null,
    private val onReorderFinish: (() -> Unit)? = null
) : RecyclerView.Adapter<AppCardAdapter.AppViewHolder>() {

    // [v1.0.5] Dùng MutableList để hoán đổi vị trí mượt ngay trong adapter khi người dùng giữ & di chuyển app
    private val apps: MutableList<AppItem> = initialApps.toMutableList()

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
        apps.clear()
        apps.addAll(newApps)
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
            val isGrabbed = !isGridMode &&
                reorderingCategoryId == categoryId &&
                reorderingPackageName == app.packageName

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
            binding.tvAppLabel.text = if (isGrabbed) "◄ ${app.label} ►" else app.label
            binding.tvAppLabel.textSize = if (isGridMode) 11f else 12f
            binding.tvAppLabel.visibility = if (prefs.showAppLabels || isGridMode || isGrabbed) View.VISIBLE else View.GONE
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

            // [v1.0.5] Cấu hình hiệu ứng viền động FocusBorderView quanh thẻ ứng dụng
            val effectiveStyle = if (isGridMode && prefs.focusBorderStyle == LauncherPrefs.FOCUS_STYLE_NONE) {
                LauncherPrefs.FOCUS_STYLE_SUBTLE
            } else {
                prefs.focusBorderStyle
            }
            binding.vFocusBorder.configure(
                style = effectiveStyle,
                accentColor = prefs.getAccentColor(),
                cornerRadiusPx = cornerPx
            )

            WaveFocusHelper.resetRecycledCard(binding.cardRoot)
            binding.cardFrame.elevation = 2f * density

            // [v1.0.5] Nếu thẻ này đang được giữ để di chuyển, tự động focus và làm nổi bật viền vàng cam
            if (isGrabbed) {
                binding.vFocusBorder.setFocusedState(focused = true, reordering = true)
                binding.tvAppLabel.setTextColor(0xFFFBBF24.toInt())
                binding.cardRoot.post { binding.cardRoot.requestFocus() }
            } else {
                binding.vFocusBorder.setFocusedState(focused = binding.cardRoot.hasFocus(), reordering = false)
            }

            // [v1.0.4] Trong lưới Tìm kiếm (isGridMode) chỉ phóng nhẹ 1.07x tại chỗ thay vì lượn sóng ngang để không đè thẻ bên cạnh
            binding.cardRoot.setOnFocusChangeListener { v, hasFocus ->
                if (isGridMode) {
                    val s = if (hasFocus) 1.07f else 1.0f
                    v.animate().scaleX(s).scaleY(s).setDuration(130).start()
                    v.z = if (hasFocus) 10f else 0f
                } else {
                    WaveFocusHelper.onCardFocusChanged(v, hasFocus, prefs.waveEffectEnabled)
                }
                binding.cardFrame.elevation = (if (hasFocus || isGrabbed) 14f else 2f) * density
                binding.vFocusBorder.setFocusedState(focused = hasFocus, reordering = isGrabbed)
                binding.tvAppLabel.setTextColor(
                    when {
                        isGrabbed -> 0xFFFBBF24.toInt()
                        hasFocus -> Color.WHITE
                        else -> 0xFFB8C4D6.toInt()
                    }
                )
            }

            binding.cardRoot.setOnClickListener {
                // [v1.0.5] Nếu đang ở chế độ sắp xếp, nhấn OK sẽ thả & lưu vị trí ứng dụng
                if (isGrabbed) {
                    onReorderFinish?.invoke()
                } else {
                    onAppClick(app)
                }
            }

            binding.cardRoot.setOnLongClickListener {
                if (isGrabbed) {
                    onReorderFinish?.invoke()
                } else {
                    onAppLongClick(app, categoryId, apps.toList())
                }
                true
            }

            binding.cardRoot.setOnKeyListener { v, keyCode, event ->
                if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false

                // [v1.0.5] Bắt phím ◄ ► để di chuyển ứng dụng liên tục khi đang giữ (Live Reorder Mode)
                if (isGrabbed) {
                    val pos = bindingAdapterPosition
                    val rv = v.parent as? RecyclerView
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (pos > 0) {
                                val moved = apps.removeAt(pos)
                                apps.add(pos - 1, moved)
                                notifyItemMoved(pos, pos - 1)
                                rv?.scrollToPosition(pos - 1)
                                // [v1.0.6] Giữ chặt focus trên thẻ đang kéo sau khi hoán đổi vị trí
                                v.post { v.requestFocus() }
                                onReorderMove?.invoke(categoryId, apps.toList())
                            }
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (pos in 0 until apps.lastIndex) {
                                val moved = apps.removeAt(pos)
                                apps.add(pos + 1, moved)
                                notifyItemMoved(pos, pos + 1)
                                rv?.scrollToPosition(pos + 1)
                                // [v1.0.6] Giữ chặt focus trên thẻ đang kéo sau khi hoán đổi vị trí
                                v.post { v.requestFocus() }
                                onReorderMove?.invoke(categoryId, apps.toList())
                            }
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            // Chặn nhảy sang hàng khác khi đang giữ app
                            return@setOnKeyListener true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER,
                        KeyEvent.KEYCODE_BUTTON_A,
                        KeyEvent.KEYCODE_BACK -> {
                            onReorderFinish?.invoke()
                            return@setOnKeyListener true
                        }
                    }
                }

                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    onAppLongClick(app, categoryId, apps.toList())
                    true
                } else {
                    false
                }
            }
        }
    }
}
