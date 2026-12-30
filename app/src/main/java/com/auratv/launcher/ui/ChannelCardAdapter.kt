package com.auratv.launcher.ui

import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.recyclerview.widget.RecyclerView
import com.auratv.launcher.data.LauncherPrefs
import com.auratv.launcher.data.TvChannelRepository
import com.auratv.launcher.databinding.ItemChannelCardBinding
import com.auratv.launcher.model.TvChannelProgram
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ChannelCardAdapter(
    private val programs: List<TvChannelProgram>,
    private val channelRepository: TvChannelRepository,
    private val prefs: LauncherPrefs,
    private val scope: CoroutineScope,
    private val onProgramClick: (TvChannelProgram) -> Unit
) : RecyclerView.Adapter<ChannelCardAdapter.ChannelViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChannelViewHolder {
        val binding = ItemChannelCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ChannelViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ChannelViewHolder, position: Int) {
        holder.bind(programs[position])
    }

    override fun getItemCount(): Int = programs.size

    inner class ChannelViewHolder(private val binding: ItemChannelCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var loadJob: Job? = null

        fun bind(program: TvChannelProgram) {
            val density = binding.root.context.resources.displayMetrics.density
            val (widthDp, heightDp) = when (prefs.cardSize) {
                LauncherPrefs.CARD_SIZE_SMALL -> 192 to 108
                LauncherPrefs.CARD_SIZE_LARGE -> 256 to 144
                else -> 224 to 126
            }

            val rootLp = binding.channelCardRoot.layoutParams
            rootLp.width = (widthDp * density).toInt()
            binding.channelCardRoot.layoutParams = rootLp

            val frameLp = binding.channelCardFrame.layoutParams
            frameLp.height = (heightDp * density).toInt()
            binding.channelCardFrame.layoutParams = frameLp

            val cornerPx = prefs.cardCornerRadiusDp * density
            binding.channelCardFrame.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
                }
            }
            binding.channelCardFrame.clipToOutline = true

            binding.tvProgramTitle.text = program.title.ifEmpty { program.description }
            binding.tvProgramTitle.visibility =
                if (prefs.showAppLabels && binding.tvProgramTitle.text.isNotEmpty()) View.VISIBLE else View.GONE

            // Async poster loading with recycled view protection
            loadJob?.cancel()
            binding.ivPoster.setImageDrawable(null)
            val posterUri = program.posterUri
            if (!posterUri.isNullOrEmpty()) {
                binding.ivPoster.tag = posterUri
                loadJob = scope.launch {
                    val bmp = channelRepository.loadPosterBitmap(posterUri)
                    if (bmp != null && binding.ivPoster.tag == posterUri) {
                        binding.ivPoster.setImageBitmap(bmp)
                    }
                }
            }

            // [v1.0.4] Áp dụng tùy chọn kiểu khung viền focus (mặc định tắt khung, chỉ dùng lượn sóng + elevation đổ bóng)
            val focusStyle = prefs.focusBorderStyle
            if (focusStyle == LauncherPrefs.FOCUS_STYLE_NONE) {
                binding.vChannelFocusBorder.visibility = View.GONE
            } else {
                val strokeDp = if (focusStyle == LauncherPrefs.FOCUS_STYLE_GLOW) 3f else 2f
                binding.vChannelFocusBorder.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = cornerPx
                    setColor(Color.TRANSPARENT)
                    setStroke((strokeDp * density).toInt(), prefs.getAccentColor())
                }
                binding.vChannelFocusBorder.visibility = View.INVISIBLE
            }

            WaveFocusHelper.resetRecycledCard(binding.channelCardRoot)
            binding.channelCardFrame.elevation = 2f * density

            binding.channelCardRoot.setOnFocusChangeListener { v, hasFocus ->
                WaveFocusHelper.onCardFocusChanged(v, hasFocus, prefs.waveEffectEnabled)
                binding.channelCardFrame.elevation = (if (hasFocus) 14f else 2f) * density
                if (focusStyle != LauncherPrefs.FOCUS_STYLE_NONE) {
                    binding.vChannelFocusBorder.visibility = if (hasFocus) View.VISIBLE else View.INVISIBLE
                }
                binding.tvProgramTitle.setTextColor(if (hasFocus) Color.WHITE else 0xFFB8C4D6.toInt())
            }

            binding.channelCardRoot.setOnClickListener {
                onProgramClick(program)
            }
        }
    }
}
