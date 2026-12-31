package com.auratv.launcher.ui

import android.graphics.Color
import android.graphics.Outline
import android.view.KeyEvent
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
    private val channelKey: String,
    private val channelTitle: String,
    private val programs: List<TvChannelProgram>,
    private val channelRepository: TvChannelRepository,
    private val prefs: LauncherPrefs,
    private val scope: CoroutineScope,
    private val onProgramClick: (TvChannelProgram) -> Unit,
    // [v1.0.5] Thêm sự kiện giữ OK trên thẻ kênh để di chuyển vị trí hoặc ẩn hàng Home Screen Channel
    private val onChannelLongClick: (String, String) -> Unit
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

            // [v1.0.5] Cấu hình hiệu ứng viền động FocusBorderView quanh thẻ Home Screen Channel
            binding.vChannelFocusBorder.configure(
                style = prefs.focusBorderStyle,
                accentColor = prefs.getAccentColor(),
                cornerRadiusPx = cornerPx
            )
            binding.vChannelFocusBorder.setFocusedState(binding.channelCardRoot.hasFocus())

            WaveFocusHelper.resetRecycledCard(binding.channelCardRoot)
            binding.channelCardFrame.elevation = 2f * density

            binding.channelCardRoot.setOnFocusChangeListener { v, hasFocus ->
                WaveFocusHelper.onCardFocusChanged(v, hasFocus, prefs.waveEffectEnabled)
                binding.channelCardFrame.elevation = (if (hasFocus) 14f else 2f) * density
                binding.vChannelFocusBorder.setFocusedState(hasFocus)
                binding.tvProgramTitle.setTextColor(if (hasFocus) Color.WHITE else 0xFFB8C4D6.toInt())
            }

            binding.channelCardRoot.setOnClickListener {
                onProgramClick(program)
            }

            // [v1.0.5] Giữ OK hoặc bấm Menu trên thẻ kênh để mở menu di chuyển lên/xuống hoặc ẩn kênh
            binding.channelCardRoot.setOnLongClickListener {
                onChannelLongClick(channelKey, channelTitle)
                true
            }
            binding.channelCardRoot.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                    onChannelLongClick(channelKey, channelTitle)
                    true
                } else {
                    false
                }
            }
        }
    }
}
