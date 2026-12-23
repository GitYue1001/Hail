package com.aistra.hail.ui.apps

import android.content.pm.ApplicationInfo
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistra.hail.R
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.databinding.ItemAppsBinding
import com.aistra.hail.databinding.ItemAppsHeaderBinding
import com.aistra.hail.utils.AppIconCache
import com.aistra.hail.utils.HPackages
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Job

sealed interface AppsListItem {
    data class Header(
        val count: Int,
        val collapsed: Boolean,
        val toggleEnabled: Boolean
    ) : AppsListItem
    data class App(val info: ApplicationInfo) : AppsListItem
}

class AppsAdapter : ListAdapter<AppsListItem, RecyclerView.ViewHolder>(DIFF) {

    companion object {
        const val TYPE_HEADER = 0
        const val TYPE_APP = 1

        val DIFF = object : DiffUtil.ItemCallback<AppsListItem>() {
            override fun areItemsTheSame(
                oldItem: AppsListItem, newItem: AppsListItem
            ): Boolean = when {
                oldItem is AppsListItem.Header && newItem is AppsListItem.Header -> true
                oldItem is AppsListItem.App && newItem is AppsListItem.App ->
                    oldItem.info.packageName == newItem.info.packageName

                else -> false
            }

            override fun areContentsTheSame(
                oldItem: AppsListItem, newItem: AppsListItem
            ): Boolean = when {
                oldItem is AppsListItem.Header && newItem is AppsListItem.Header -> oldItem == newItem
                oldItem is AppsListItem.App && newItem is AppsListItem.App ->
                    (oldItem.info.flags and ApplicationInfo.FLAG_INSTALLED) ==
                        (newItem.info.flags and ApplicationInfo.FLAG_INSTALLED) &&
                        HailData.isChecked(oldItem.info.packageName) ==
                        HailData.isChecked(newItem.info.packageName)

                else -> false
            }
        }
    }

    lateinit var onItemClickListener: OnItemClickListener
    lateinit var onItemCheckedChangeListener: OnItemCheckedChangeListener
    var onHeaderClickListener: () -> Unit = {}
    private var loadIconJob: Job? = null

    override fun getItemViewType(position: Int): Int = when (currentList[position]) {
        is AppsListItem.Header -> TYPE_HEADER
        is AppsListItem.App -> TYPE_APP
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderViewHolder(ItemAppsHeaderBinding.inflate(inflater, parent, false))
        } else {
            ViewHolder(ItemAppsBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = currentList[position]) {
            is AppsListItem.Header -> (holder as HeaderViewHolder).bind(item)
            is AppsListItem.App -> (holder as ViewHolder).bindInfo(item.info)
        }
    }

    fun onDestroy() {
        if (loadIconJob?.isActive == true) loadIconJob?.cancel()
    }

    inner class ViewHolder(private val binding: ItemAppsBinding) : RecyclerView.ViewHolder(binding.root) {
        lateinit var info: ApplicationInfo
        private val pkg get() = info.packageName

        /**
         * Flag that view data is being updated to avoid triggering the event.
         * */
        private var updating = false

        init {
            binding.root.apply {
                setOnClickListener { onItemClickListener.onItemClick(binding.appStar) }
                isLongClickable = true
            }
            binding.appStar.setOnCheckedChangeListener { button, isChecked ->
                if (!updating) onItemCheckedChangeListener.onItemCheckedChange(button, isChecked, pkg)
            }
        }

        fun bindInfo(info: ApplicationInfo) {
            updating = true
            this.info = info
            val frozen = AppManager.isAppFrozen(pkg)

            binding.appIcon.apply {
                loadIconJob = AppIconCache.loadIconBitmapAsync(
                    context, info, HPackages.myUserId, this, HailData.grayscaleIcon && frozen
                )
            }
            binding.appName.apply {
                val name = info.loadLabel(context.packageManager)
                text = if (!HailData.grayscaleIcon && frozen) "❄️$name" else name
                isEnabled = !HailData.grayscaleIcon || !frozen
                if (HPackages.isAppUninstalled(pkg)) setTextColor(
                    MaterialColors.getColor(
                        this, androidx.appcompat.R.attr.colorError
                    )
                )
                else setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
            }
            binding.appDesc.apply {
                text = pkg
                isEnabled = !HailData.grayscaleIcon || !frozen
            }
            binding.appStar.isChecked = HailData.isChecked(pkg)
            updating = false
        }
    }

    inner class HeaderViewHolder(
        private val binding: ItemAppsHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        init {
            binding.root.setOnClickListener { onHeaderClickListener() }
        }

        fun bind(item: AppsListItem.Header) {
            val view = binding.root
            val title = view.context.getString(R.string.label_checked_apps, item.count)
            binding.checkedAppsTitle.text = title
            view.isClickable = item.toggleEnabled
            view.isFocusable = item.toggleEnabled
            binding.checkedAppsChevron.visibility =
                if (item.toggleEnabled) View.VISIBLE else View.INVISIBLE
            binding.checkedAppsChevron.rotation = if (item.collapsed) 0f else 180f
            view.contentDescription = if (item.toggleEnabled) {
                val action = view.context.getString(
                    if (item.collapsed) R.string.action_expand_checked_apps
                    else R.string.action_collapse_checked_apps
                )
                "$title, $action"
            } else title
        }
    }

    interface OnItemClickListener {
        fun onItemClick(buttonView: CompoundButton)
    }

    interface OnItemCheckedChangeListener {
        fun onItemCheckedChange(buttonView: CompoundButton, isChecked: Boolean, packageName: String)
    }
}
