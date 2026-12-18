package com.dotlauncher.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.recyclerview.widget.RecyclerView
import com.dotlauncher.app.R
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.util.IconProcessor
import com.dotlauncher.app.util.NotificationStateHolder
import kotlinx.coroutines.launch

class DockAdapter(
    private val scope: LifecycleCoroutineScope,
    private val prefs: LauncherPrefs,
    private val onClick: (AppItem) -> Unit,
    private val onLongClick: (AppItem, View) -> Unit
) : RecyclerView.Adapter<DockAdapter.Holder>() {
    private val apps = mutableListOf<AppItem>()
    fun submit(values: List<AppItem>) {
        apps.clear()
        apps.addAll(values.take(prefs.dockSlots))
        notifyDataSetChanged()
    }

    fun move(from: Int, to: Int) {
        if (from in apps.indices && to in apps.indices) {
            val value = apps.removeAt(from)
            apps.add(to, value)
            notifyItemMoved(from, to)
        }
    }

    fun values() = apps.toList()
    override fun getItemCount() = apps.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_app_icon, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val app = apps[position]
        holder.itemView.minimumHeight = 0
        holder.label.visibility = View.GONE
        (holder.icon.parent as? View)?.let { iconContainer ->
            val size = (prefs.iconSizeDp * holder.itemView.resources.displayMetrics.density).toInt()
            iconContainer.layoutParams = iconContainer.layoutParams.apply {
                width = size
                height = size
            }
        }
        holder.itemView.setOnClickListener { onClick(app) }
        holder.itemView.setOnLongClickListener { onLongClick(app, holder.itemView); true }
        holder.icon.tag = app.key
        holder.dot.visibility = if (app.packageName in NotificationStateHolder.state.value) View.VISIBLE else View.GONE
        scope.launch {
            runCatching { IconProcessor.icon(holder.itemView.context, app, prefs) }.getOrNull()?.let {
                if (holder.icon.tag == app.key) holder.icon.setImageDrawable(it)
            }
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.app_icon)
        val dot: View = view.findViewById(R.id.notification_dot)
        val label: View = view.findViewById(R.id.app_label)
    }
}
