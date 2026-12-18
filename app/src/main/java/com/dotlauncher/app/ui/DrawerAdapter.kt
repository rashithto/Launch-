package com.dotlauncher.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.LifecycleCoroutineScope
import com.dotlauncher.app.R
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.util.IconProcessor
import com.dotlauncher.app.util.NotificationStateHolder
import kotlinx.coroutines.launch

class DrawerAdapter(
    private val scope: LifecycleCoroutineScope,
    private val prefs: LauncherPrefs,
    private val onClick: (AppItem) -> Unit,
    private val onLongClick: (AppItem, View) -> Unit
) : RecyclerView.Adapter<DrawerAdapter.Holder>() {
    private val apps = mutableListOf<AppItem>()
    fun submit(values: List<AppItem>) {
        apps.clear()
        apps.addAll(values)
        notifyDataSetChanged()
    }
    fun itemAt(index: Int): AppItem? = apps.getOrNull(index)
    fun indexFor(letter: Char): Int = apps.indexOfFirst { (it.label.firstOrNull()?.uppercaseChar() ?: '#') >= letter }
        .let { if (it < 0) apps.lastIndex.coerceAtLeast(0) else it }

    override fun getItemCount() = apps.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_drawer_app, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val app = apps[position]
        holder.label.text = prefs.customLabel(app.key) ?: app.label
        holder.label.visibility = if (prefs.showDrawerLabels) View.VISIBLE else View.GONE
        (holder.icon.parent as? View)?.let { iconContainer ->
            val size = (prefs.iconSizeDp * holder.itemView.resources.displayMetrics.density).toInt()
            iconContainer.layoutParams = iconContainer.layoutParams.apply {
                width = size
                height = size
            }
        }
        holder.icon.tag = app.key
        holder.dot.visibility = if (app.packageName in NotificationStateHolder.state.value) View.VISIBLE else View.GONE
        holder.itemView.setOnClickListener { onClick(app) }
        holder.itemView.setOnLongClickListener { onLongClick(app, holder.itemView); true }
        scope.launch {
            runCatching { IconProcessor.icon(holder.itemView.context, app, prefs) }.getOrNull()?.let {
                if (holder.icon.tag == app.key) holder.icon.setImageDrawable(it)
            }
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.app_icon)
        val label: TextView = view.findViewById(R.id.app_label)
        val dot: View = view.findViewById(R.id.notification_dot)
    }
}
