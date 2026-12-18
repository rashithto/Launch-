package com.dotlauncher.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.RecyclerView
import com.dotlauncher.app.R
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.model.HomeEntry
import com.dotlauncher.app.util.IconProcessor
import com.dotlauncher.app.util.NotificationStateHolder
import kotlinx.coroutines.launch

class HomeGridAdapter(
    private val scope: LifecycleCoroutineScope,
    private val prefs: LauncherPrefs,
    private val apps: () -> Map<String, AppItem>,
    private val onClick: (HomeEntry) -> Unit,
    private val onLongClick: (HomeEntry, View) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val entries = mutableListOf<HomeEntry>()
    private val notifications get() = NotificationStateHolder.state.value

    fun submit(values: List<HomeEntry>) {
        entries.clear()
        entries.addAll(values)
        notifyDataSetChanged()
    }

    fun move(from: Int, to: Int) {
        if (from !in entries.indices || to !in entries.indices) return
        val item = entries.removeAt(from)
        entries.add(to, item)
        notifyItemMoved(from, to)
    }

    fun values(): List<HomeEntry> = entries.toList()

    override fun getItemViewType(position: Int): Int = if (entries[position].isFolder) 1 else 0
    override fun getItemCount() = entries.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layout = if (viewType == 1) R.layout.item_folder_icon else R.layout.item_app_icon
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return TileHolder(view, viewType == 1)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val tile = holder as TileHolder
        val entry = entries[position]
        tile.itemView.setOnClickListener { onClick(entry) }
        tile.itemView.setOnLongClickListener { onLongClick(entry, tile.itemView); true }
        if (entry.isFolder) {
            val folder = entry.folder ?: return
            tile.label.text = folder.title
            tile.label.visibility = if (prefs.showHomeLabels) View.VISIBLE else View.GONE
            FolderPreviewHelper.bind(tile.itemView.context, tile.folderIcons, folder, apps(), prefs, scope)
            tile.dot.visibility = if (folder.appKeys.any { apps()[it]?.packageName in notifications }) View.VISIBLE else View.GONE
        } else {
            val app = entry.appKey?.let(apps()::get)
            if (app == null) {
                tile.label.text = "Unavailable"
                tile.icon.setImageDrawable(null)
                return
            }
            tile.label.text = prefs.customLabel(app.key) ?: app.label
            tile.label.visibility = if (prefs.showHomeLabels) View.VISIBLE else View.GONE
            tile.dot.visibility = if (app.packageName in notifications) View.VISIBLE else View.GONE
            tile.icon.tag = app.key
            (tile.icon.parent as? View)?.let { iconContainer ->
                val size = (prefs.iconSizeDp * tile.itemView.resources.displayMetrics.density).toInt()
                iconContainer.layoutParams = iconContainer.layoutParams.apply {
                    width = size
                    height = size
                }
            }
            tile.icon.setImageDrawable(null)
            scope.launch {
                runCatching { IconProcessor.icon(tile.itemView.context, app, prefs) }.getOrNull()?.let {
                    if (tile.icon.tag == app.key) tile.icon.setImageDrawable(it)
                }
            }
        }
    }

    class TileHolder(view: View, isFolder: Boolean) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.app_icon)
        val label: TextView = view.findViewById(if (isFolder) R.id.folder_label else R.id.app_label)
        val dot: View = view.findViewById(if (isFolder) R.id.folder_dot else R.id.notification_dot)
        val folderIcons: GridLayout = if (isFolder) view.findViewById(R.id.folder_icons) else GridLayout(view.context)
    }
}
