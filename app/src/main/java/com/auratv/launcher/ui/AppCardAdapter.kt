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
    private val onAppLongClick: (AppItem, String, List<AppItem>) -> Unit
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

            // Apply configurable card size (Small / Medium / Large)
            val (widthDp, heightDp) = when (prefs.cardSize) {
                LauncherPrefs.CARD_SIZE_SMALL -> 148 to 84
                LauncherPrefs.CARD_SIZE_LARGE -> 208 to 117
                else -> 176 to 99
            }
            val rootLp = binding.cardRoot.layoutParams
            rootLp.width = (widthDp * density).toInt()
            binding.cardRoot.layoutParams = rootLp

            val frameLp = binding.cardFrame.layoutParams
            frameLp.height = (heightDp * density).toInt()
            binding.cardFrame.layoutParams = frameLp

            val cornerPx = prefs.cardCornerRadiusDp * density
            binding.cardFrame.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                }
            }
            binding.cardFrame.clipToOutline = true

            // App Label & Lock Badge
            binding.tvAppLabel.text = app.label
            binding.tvAppLabel.visibility = if (prefs.showAppLabels) View.VISIBLE else View.GONE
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

            // Focus border drawable with user-chosen accent color
            val accentColor = prefs.getAccentColor()
            val borderDrawable = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerPx
                setColor(Color.TRANSPARENT)
                setStroke((3 * density).toInt(), accentColor)
            }
            binding.vFocusBorder.background = borderDrawable

            WaveFocusHelper.resetRecycledCard(binding.cardRoot)

            binding.cardRoot.setOnFocusChangeListener { v, hasFocus ->
                WaveFocusHelper.onCardFocusChanged(v, hasFocus, prefs.waveEffectEnabled)
                binding.vFocusBorder.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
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
