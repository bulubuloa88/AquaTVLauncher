package com.auratv.launcher.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.auratv.launcher.data.AppRepository
import com.auratv.launcher.data.LauncherPrefs
import com.auratv.launcher.data.TvChannelRepository
import com.auratv.launcher.databinding.ItemCategoryRowBinding
import com.auratv.launcher.model.AppItem
import com.auratv.launcher.model.CategoryRow
import com.auratv.launcher.model.TvChannelProgram
import kotlinx.coroutines.CoroutineScope

class CategoryRowAdapter(
    private val appRepository: AppRepository,
    private val channelRepository: TvChannelRepository,
    private val prefs: LauncherPrefs,
    private val scope: CoroutineScope,
    private val onAppClick: (AppItem) -> Unit,
    private val onAppLongClick: (AppItem, String, List<AppItem>) -> Unit,
    private val onProgramClick: (TvChannelProgram) -> Unit,
    // [v1.0.5] Truyền callback giữ OK trên kênh TV và callback chế độ sắp xếp ứng dụng trực tiếp
    private val onChannelLongClick: (String, String) -> Unit,
    private val onReorderMove: (String, List<AppItem>) -> Unit,
    private val onReorderFinish: () -> Unit
) : RecyclerView.Adapter<CategoryRowAdapter.CategoryViewHolder>() {

    private var rows: List<CategoryRow> = emptyList()
    private val sharedAppPool = RecyclerView.RecycledViewPool()
    private val sharedChannelPool = RecyclerView.RecycledViewPool()

    // [v1.0.5] Lưu trạng thái ứng dụng đang được giữ để di chuyển trực tiếp
    private var reorderingCategoryId: String? = null
    private var reorderingPackageName: String? = null

    fun setReorderingState(categoryId: String?, packageName: String?) {
        reorderingCategoryId = categoryId
        reorderingPackageName = packageName
        notifyDataSetChanged()
    }

    fun submitRows(newRows: List<CategoryRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CategoryViewHolder {
        val binding = ItemCategoryRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CategoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CategoryViewHolder, position: Int) {
        holder.bind(rows[position])
    }

    override fun getItemCount(): Int = rows.size

    inner class CategoryViewHolder(private val binding: ItemCategoryRowBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.rvApps.layoutManager =
                LinearLayoutManager(binding.root.context, LinearLayoutManager.HORIZONTAL, false)
            binding.rvApps.itemAnimator = null
        }

        fun bind(row: CategoryRow) {
            binding.rowHeader.visibility = if (prefs.showCategoryTitles) View.VISIBLE else View.GONE
            binding.tvCategoryTitle.text = row.title
            if (row.isTvChannel) {
                binding.tvCategoryCount.text = "(${row.channelPrograms.size})"
                binding.rvApps.setRecycledViewPool(sharedChannelPool)
                binding.rvApps.adapter = ChannelCardAdapter(
                    channelKey = row.id,
                    channelTitle = row.title,
                    programs = row.channelPrograms,
                    channelRepository = channelRepository,
                    prefs = prefs,
                    scope = scope,
                    onProgramClick = onProgramClick,
                    onChannelLongClick = onChannelLongClick
                )
            } else {
                binding.tvCategoryCount.text = "(${row.apps.size})"
                binding.rvApps.setRecycledViewPool(sharedAppPool)
                binding.rvApps.adapter = AppCardAdapter(
                    categoryId = row.id,
                    initialApps = row.apps,
                    appRepository = appRepository,
                    prefs = prefs,
                    onAppClick = onAppClick,
                    onAppLongClick = onAppLongClick,
                    reorderingCategoryId = reorderingCategoryId,
                    reorderingPackageName = reorderingPackageName,
                    onReorderMove = onReorderMove,
                    onReorderFinish = onReorderFinish
                )
            }
        }
    }
}
