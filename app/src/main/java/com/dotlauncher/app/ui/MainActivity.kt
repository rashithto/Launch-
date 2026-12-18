package com.dotlauncher.app.ui

import android.app.AlarmManager
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings
import android.provider.AlarmClock
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog as CompatAlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dotlauncher.app.R
import com.dotlauncher.app.data.AppRepository
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.model.FolderItem
import com.dotlauncher.app.model.HomeEntry
import com.dotlauncher.app.model.WidgetEntry
import com.dotlauncher.app.service.DotAccessibilityService
import com.dotlauncher.app.util.BiometricVaultHelper
import com.dotlauncher.app.util.NotificationStateHolder
import com.dotlauncher.app.util.TypefaceHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var repo: AppRepository
    private lateinit var root: View
    private lateinit var homeGrid: RecyclerView
    private lateinit var dockView: RecyclerView
    private lateinit var drawerOverlay: View
    private lateinit var drawerSearch: EditText
    private lateinit var drawerList: RecyclerView
    private lateinit var drawerCount: TextView
    private lateinit var drawerVault: TextView
    private lateinit var homeAdapter: HomeGridAdapter
    private lateinit var dockAdapter: DockAdapter
    private lateinit var drawerAdapter: DrawerAdapter
    private lateinit var widgetHost: LauncherAppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private val appItems = mutableListOf<AppItem>()
    private val folders = mutableListOf<FolderItem>()
    private var folderDialog: android.app.Dialog? = null
    private var pendingWidgetId = -1
    private var currentFilter = ""

    private val widgetPicker: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result -> handleWidgetPicked(result) }
    private val widgetBindRequest: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) {
                discardPendingWidget("Widget permission was not granted")
            } else {
                completeWidgetSelection()
            }
        }
    private val widgetConfiguration: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (pendingWidgetId < 0) return@registerForActivityResult
            if (result.resultCode == RESULT_OK) {
                addWidget(pendingWidgetId)
                pendingWidgetId = -1
            } else {
                discardPendingWidget("Widget setup was cancelled")
            }
        }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra("level", -1) ?: -1
            val scale = intent?.getIntExtra("scale", 100) ?: 100
            val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
            val charging = intent?.getIntExtra("status", -1) in setOf(2, 5)
            findViewById<TextView>(R.id.battery).text = "${if (charging) "CHG" else "BAT"} $pct%"
        }
    }
    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            findViewById<TextView>(R.id.date).text =
                SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date()).uppercase(Locale.getDefault())
            updateAlarm()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContentView(R.layout.activity_main)
        prefs = (application as com.dotlauncher.app.DotLauncherApp).launcherPrefs
        repo = AppRepository(this)
        root = findViewById(R.id.root)
        homeGrid = findViewById(R.id.home_grid)
        dockView = findViewById(R.id.dock)
        drawerOverlay = findViewById(R.id.drawer_overlay)
        drawerSearch = findViewById(R.id.drawer_search)
        drawerList = findViewById(R.id.drawer_list)
        drawerCount = findViewById(R.id.drawer_count)
        drawerVault = findViewById(R.id.drawer_vault)
        widgetHost = LauncherAppWidgetHost(this, WIDGET_HOST_ID)
        widgetManager = getSystemService(AppWidgetManager::class.java)
        pendingWidgetId = savedInstanceState?.getInt(STATE_PENDING_WIDGET_ID, -1) ?: -1
        setupInsets()
        setupGlance()
        setupAdapters()
        setupDrawer()
        setupWidgets()
        setupGestures()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    folderDialog?.isShowing == true -> folderDialog?.dismiss()
                    drawerOverlay.visibility == View.VISIBLE -> closeDrawer()
                    else -> Unit
                }
            }
        })
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(this, clockReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }, ContextCompat.RECEIVER_EXPORTED)
        updateAlarm()
        findViewById<View>(R.id.search_pill).setOnClickListener { openDrawer(true) }
        findViewById<View>(R.id.search_pill).setOnLongClickListener { showEmptyMenu(); true }
        findViewById<View>(R.id.glance_card).setOnClickListener { openClock() }
        findViewById<View>(R.id.glance_card).setOnLongClickListener { openSettings(); true }
        lifecycleScope.launch {
            NotificationStateHolder.state.collect {
                homeAdapter.notifyDataSetChanged()
                dockAdapter.notifyDataSetChanged()
                drawerAdapter.notifyDataSetChanged()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            widgetHost.startListening()
        } catch (_: SecurityException) {
            Toast.makeText(this, "Widget access was denied by the system", Toast.LENGTH_SHORT).show()
        } catch (_: IllegalStateException) {
            Toast.makeText(this, "Widgets could not be connected", Toast.LENGTH_SHORT).show()
        }
        renderWidgets()
    }

    override fun onResume() {
        super.onResume()
        if (::repo.isInitialized) {
            refreshApps()
            updateAlarm()
        }
    }

    override fun onStop() {
        widgetHost.stopListening()
        super.onStop()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(clockReceiver) }
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_PENDING_WIDGET_ID, pendingWidgetId)
        super.onSaveInstanceState(outState)
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            drawerOverlay.updatePadding(bottom = (ime.bottom - bars.bottom).coerceAtLeast(0))
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(drawerOverlay,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    val nav = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).bottom
                    val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                    drawerOverlay.updatePadding(bottom = (ime - nav).coerceAtLeast(0))
                    return insets
                }
            })
        ViewCompat.requestApplyInsets(root)
    }

    private fun setupGlance() {
        val date = findViewById<TextView>(R.id.date)
        date.text = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date()).uppercase(Locale.getDefault())
        findViewById<TextView>(R.id.clock).typeface = TypefaceHelper.dot(this)
        findViewById<TextView>(R.id.date).typeface = TypefaceHelper.dot(this)
        findViewById<TextView>(R.id.battery).typeface = TypefaceHelper.dot(this)
        findViewById<TextView>(R.id.alarm).typeface = TypefaceHelper.dot(this)
        findViewById<TextView>(R.id.alarm).setOnClickListener { openClock() }
    }

    private fun updateAlarm() {
        val alarm = getSystemService(AlarmManager::class.java).nextAlarmClock
        findViewById<TextView>(R.id.alarm).text = alarm?.let {
            "ALARM ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it.triggerTime))}"
        } ?: "NO ALARM"
    }

    private fun setupAdapters() {
        homeAdapter = HomeGridAdapter(lifecycleScope, prefs, { appItems.associateBy { it.key } },
            { entry ->
                entry.folder?.let(::openFolder) ?: entry.appKey?.let { appItems.find { app -> app.key == it }?.let(::launchApp) }
            }, { entry, anchor ->
                if (entry.folder != null) showFolderActions(entry.folder)
                else showContextMenu(entry.appKey?.let(::findApp), anchor, entry)
            })
        homeGrid.layoutManager = GridLayoutManager(this, prefs.columns)
        homeGrid.adapter = homeAdapter
        homeGrid.setOnLongClickListener { showEmptyMenu(); true }
        dockAdapter = DockAdapter(lifecycleScope, prefs, ::launchApp) { app, anchor -> showContextMenu(app, anchor) }
        dockView.layoutManager = GridLayoutManager(this, prefs.dockSlots)
        dockView.adapter = dockAdapter
        dockView.setOnLongClickListener { showEmptyMenu(); true }
        drawerAdapter = DrawerAdapter(lifecycleScope, prefs, ::launchApp) { app, anchor -> showContextMenu(app, anchor) }
        drawerList.layoutManager = LinearLayoutManager(this)
        drawerList.adapter = drawerAdapter
        val alphabetScroller = findViewById<AlphabetScrollerView>(R.id.alphabet_scroller)
        val alphabetPreview = findViewById<TextView>(R.id.alphabet_preview).apply {
            typeface = TypefaceHelper.dot(this@MainActivity)
        }
        alphabetScroller.onLetterSelected = { letter ->
            val index = drawerAdapter.indexFor(letter)
            if (drawerAdapter.itemCount > 0) (drawerList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, 0)
            alphabetPreview.text = letter.toString()
            alphabetPreview.visibility = View.VISIBLE
            alphabetPreview.post {
                val scrollerLocation = IntArray(2)
                val panelLocation = IntArray(2)
                alphabetScroller.getLocationOnScreen(scrollerLocation)
                findViewById<View>(R.id.drawer_panel).getLocationOnScreen(panelLocation)
                val letterIndex = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ".indexOf(letter).coerceAtLeast(0)
                val fraction = letterIndex.toFloat() / 26f
                val target = scrollerLocation[1] + fraction * alphabetScroller.height -
                    panelLocation[1] - alphabetPreview.height / 2f
                alphabetPreview.translationY = target.coerceIn(
                    0f, (findViewById<View>(R.id.drawer_panel).height - alphabetPreview.height).toFloat()
                )
            }
        }
        alphabetScroller.onSelectionEnded = { alphabetPreview.visibility = View.GONE }
        val homeTouch = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN or
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            override fun onMove(recyclerView: RecyclerView, source: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = source.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                val first = homeAdapter.values().getOrNull(from) ?: return false
                val second = homeAdapter.values().getOrNull(to) ?: return false
                if (!first.isFolder && second.folder != null) {
                    first.appKey?.let { key -> if (key !in second.folder.appKeys) second.folder.appKeys.add(key) }
                    homeAdapter.submit(homeAdapter.values().filterIndexed { index, _ -> index != from })
                    persistHome()
                    source.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    return true
                }
                if (first.folder != null && !second.isFolder) {
                    second.appKey?.let { key -> if (key !in first.folder.appKeys) first.folder.appKeys.add(key) }
                    homeAdapter.submit(homeAdapter.values().filterIndexed { index, _ -> index != to })
                    persistHome()
                    source.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    return true
                }
                if (!first.isFolder && !second.isFolder && first.appKey != second.appKey) {
                    val folder = FolderItem("folder-${System.currentTimeMillis()}", "Folder",
                        listOfNotNull(first.appKey, second.appKey).toMutableList())
                    folders += folder
                    val values = homeAdapter.values().toMutableList()
                    values.removeAt(maxOf(from, to))
                    values.removeAt(minOf(from, to))
                    values.add(minOf(from, to), HomeEntry(folder.id, folder = folder))
                    homeAdapter.submit(values)
                    persistHome()
                    source.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    return true
                }
                homeAdapter.move(from, to)
                persistHome()
                return true
            }
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        }
        ItemTouchHelper(homeTouch).attachToRecyclerView(homeGrid)
        val dockTouch = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            override fun onMove(rv: RecyclerView, source: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                dockAdapter.move(source.bindingAdapterPosition, target.bindingAdapterPosition)
                prefs.saveDock(dockAdapter.values().map { it.key })
                return true
            }
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        }
        ItemTouchHelper(dockTouch).attachToRecyclerView(dockView)
    }

    private fun setupDrawer() {
        drawerSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentFilter = s?.toString().orEmpty()
                findViewById<View>(R.id.drawer_clear).visibility =
                    if (currentFilter.isBlank()) View.GONE else View.VISIBLE
                filterDrawer()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        findViewById<View>(R.id.drawer_clear).setOnClickListener { drawerSearch.setText("") }
        drawerVault.setOnClickListener { openVault() }
        findViewById<View>(R.id.drawer_settings).setOnClickListener { openSettings() }
        drawerList.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var downX = 0f
            private var downY = 0f
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaY = event.y - downY
                        if (deltaY > dp(64) && kotlin.math.abs(event.x - downX) < dp(48) &&
                            !rv.canScrollVertically(-1)) {
                            closeDrawer()
                            downY = event.y
                            return true
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        downX = 0f
                        downY = 0f
                    }
                }
                return false
            }
        })
    }

    private fun setupWidgets() {
        findViewById<View>(R.id.widget_scroll).setOnLongClickListener { showEmptyMenu(); true }
        findViewById<View>(R.id.home_content).setOnLongClickListener { showEmptyMenu(); true }
        findViewById<View>(R.id.widget_add).setOnClickListener { pickWidget() }
    }

    private fun setupGestures() {
        HomeGestureHelper(findViewById(R.id.home_content),
            onSwipeDown = { if (prefs.swipeDownNotifications) requestGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Open notification shade") },
            onDoubleTap = { if (prefs.doubleTapLock && android.os.Build.VERSION.SDK_INT >= 28) requestGlobalAction(
                android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "Lock screen") },
            onSwipeUp = { openDrawer(prefs.autoKeyboard) })
        dockView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var downX = 0f
            private var downY = 0f
            override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaY = event.y - downY
                        if (deltaY < -dp(48) && kotlin.math.abs(event.x - downX) < dp(48)) {
                            openDrawer(prefs.autoKeyboard)
                            downY = event.y
                            return true
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        downX = 0f
                        downY = 0f
                    }
                }
                return false
            }
        })
    }

    private fun refreshApps() {
        lifecycleScope.launch {
            val loaded = repo.loadApps()
            appItems.clear()
            appItems.addAll(loaded)
            folders.clear()
            folders.addAll(prefs.folders())
            (homeGrid.layoutManager as? GridLayoutManager)?.spanCount = prefs.columns
            (dockView.layoutManager as? GridLayoutManager)?.spanCount = prefs.dockSlots
            val allKeys = loaded.map { it.key }.toSet()
            val pinned = prefs.pinned().filter { it in allKeys }.take(prefs.columns * prefs.rows).toMutableList()
            val dockKeys = prefs.dock().filter { it in allKeys }.take(prefs.dockSlots)
            if (pinned.isEmpty() && loaded.isNotEmpty()) {
                val initialDock = dockKeys.ifEmpty { loaded.take(prefs.dockSlots).map { it.key } }
                if (prefs.dock().isEmpty()) prefs.saveDock(initialDock)
                pinned.addAll(loaded.map { it.key }.filterNot { it in initialDock }.take(prefs.columns * prefs.rows))
                prefs.savePinned(pinned)
            }
            val folderEntries = folders.map { HomeEntry(it.id, folder = it) }
            homeAdapter.submit(pinned.map { HomeEntry("app:$it", appKey = it) } + folderEntries)
            dockAdapter.submit(prefs.dock().mapNotNull(::findApp))
            filterDrawer()
            renderWidgets()
        }
    }

    private fun filterDrawer() {
        val hidden = prefs.hidden()
        val visible = appItems.filter { app ->
            app.key !in hidden && (
                currentFilter.isBlank() ||
                    app.label.contains(currentFilter, true) ||
                    app.packageName.contains(currentFilter, true)
                )
        }
        drawerAdapter.submit(visible)
        drawerCount.text = visible.size.toString()
        drawerVault.visibility = View.VISIBLE
        drawerVault.text = if (currentFilter.equals("hidden", true)) "Vault" else "⌑"
    }

    private fun openDrawer(focus: Boolean) {
        drawerOverlay.visibility = View.VISIBLE
        drawerOverlay.alpha = 0f
        drawerOverlay.translationY = 48f * resources.displayMetrics.density
        drawerOverlay.animate().alpha(1f).translationY(0f).setDuration(220).start()
        if (focus) {
            drawerSearch.requestFocus()
            drawerSearch.postDelayed({
                getSystemService(InputMethodManager::class.java)
                    .showSoftInput(drawerSearch, InputMethodManager.SHOW_IMPLICIT)
            }, 120)
        } else {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(drawerSearch.windowToken, 0)
        }
    }

    private fun closeDrawer() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(drawerSearch.windowToken, 0)
        drawerOverlay.animate().alpha(0f).translationY(32f * resources.displayMetrics.density)
            .setDuration(160).withEndAction {
                drawerOverlay.visibility = View.GONE
                drawerOverlay.translationY = 0f
                drawerSearch.setText("")
            }.start()
    }

    private fun launchApp(app: AppItem) {
        try {
            getSystemService(android.content.pm.LauncherApps::class.java)
                .startMainActivity(app.componentName, app.user, Rect(), Bundle())
            closeDrawerIfOpen()
        } catch (_: SecurityException) {
            Toast.makeText(this, "This profile does not allow launching this app", Toast.LENGTH_SHORT).show()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "App is no longer available", Toast.LENGTH_SHORT).show()
            refreshApps()
        }
    }

    private fun closeDrawerIfOpen() {
        if (drawerOverlay.visibility == View.VISIBLE) closeDrawer()
    }

    private fun showContextMenu(app: AppItem?, anchor: View, entry: HomeEntry? = null) {
        if (app == null) {
            entry?.folder?.let { showFolderActions(it) }
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_app_context, null)
        view.findViewById<TextView>(R.id.context_app_name).text = prefs.customLabel(app.key) ?: app.label
        NotificationStateHolder.state.value[app.packageName]?.let { summary ->
            view.findViewById<TextView>(R.id.context_notification).apply {
                text = "${summary.count} notification${if (summary.count == 1) "" else "s"}" +
                    listOfNotNull(summary.title, summary.text).joinToString(" · ").takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
                visibility = View.VISIBLE
            }
        }
        val actions = view.findViewById<LinearLayout>(R.id.context_actions)
        var contextDialog: androidx.appcompat.app.AlertDialog? = null
        fun action(label: String, onClick: () -> Unit) {
            val button = TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(getColor(R.color.primary_text))
                setPadding(12, 14, 12, 14)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    contextDialog?.dismiss()
                    onClick()
                }
            }
            actions.addView(button)
        }
        val pinned = prefs.pinned()
        val dock = prefs.dock()
        action(if (app.key in pinned) "Unpin from Home" else "Pin to Home") {
            if (app.key in pinned) {
                pinned.remove(app.key)
            } else {
                if (pinned.size >= prefs.columns * prefs.rows) {
                    Toast.makeText(this, "Home grid is full; increase its size in Settings", Toast.LENGTH_SHORT).show()
                    return@action
                }
                pinned.add(app.key)
            }
            prefs.savePinned(pinned)
            refreshApps()
        }
        action(if (app.key in dock) "Move from Dock" else "Move to Dock") {
            if (app.key in dock) dock.remove(app.key)
            else {
                if (dock.size >= prefs.dockSlots) dock.removeAt(dock.lastIndex)
                dock.add(app.key)
                pinned.remove(app.key)
                prefs.savePinned(pinned)
            }
            prefs.saveDock(dock)
            refreshApps()
        }
        action("Add to Folder") { chooseFolderFor(app) }
        action("Rename App / Reset") {
            val input = EditText(this).apply {
                setText(prefs.customLabel(app.key) ?: app.label)
                setSelection(text.length)
            }
            MaterialAlertDialogBuilder(this).setTitle("Rename app").setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.setCustomLabel(app.key, input.text.toString())
                    refreshApps()
                }.setNeutralButton("Reset") { _, _ ->
                    prefs.setCustomLabel(app.key, null)
                    refreshApps()
                }.setNegativeButton("Cancel", null).show()
        }
        action(if (app.key in prefs.hidden()) "Unhide App" else "Hide App") {
            val hidden = prefs.hidden()
            if (app.key in hidden) hidden.remove(app.key) else hidden.add(app.key)
            prefs.saveHidden(hidden)
            refreshApps()
        }
        action("App Info") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
        }
        if (canUninstall(app)) action("Uninstall") {
            runCatching { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))) }
                .onFailure { Toast.makeText(this, "Unable to open uninstall screen", Toast.LENGTH_SHORT).show() }
        }
        shortcutActions(app, actions) { contextDialog?.dismiss() }
        val dialog = MaterialAlertDialogBuilder(this).setView(view).create()
        contextDialog = dialog
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    }

    private fun shortcutActions(app: AppItem, actions: LinearLayout, onClose: () -> Unit) {
        val launcherApps = getSystemService(android.content.pm.LauncherApps::class.java)
        if (!launcherApps.hasShortcutHostPermission()) return
        val shortcuts = runCatching {
            launcherApps.getShortcuts(
                android.content.pm.LauncherApps.ShortcutQuery()
                    .setPackage(app.packageName)
                    .setQueryFlags(android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        android.content.pm.LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
                app.user
            ).orEmpty().take(4)
        }.getOrDefault(emptyList())
        shortcuts.forEach { shortcut ->
            val row = TextView(this).apply {
                text = "Shortcut · ${shortcut.shortLabel ?: shortcut.id}"
                textSize = 14f
                setTextColor(getColor(R.color.secondary_text))
                setPadding(12, 10, 12, 10)
                setOnClickListener {
                    onClose()
                    try {
                        launcherApps.startShortcut(app.packageName, shortcut.id, null, null, app.user)
                    } catch (_: SecurityException) {
                        Toast.makeText(this@MainActivity, "Shortcut is not available", Toast.LENGTH_SHORT).show()
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(this@MainActivity, "Shortcut target is not available", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            actions.addView(row)
        }
    }

    private fun canUninstall(app: AppItem): Boolean = runCatching {
        val info = packageManager.getApplicationInfo(app.packageName, 0)
        info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0
    }.getOrDefault(false)

    private fun chooseFolderFor(app: AppItem) {
        val options = folders.map { it.title }.toMutableList().apply { add("Create new folder") }
        MaterialAlertDialogBuilder(this).setTitle("Add to Folder").setItems(options.toTypedArray()) { _, which ->
            val folder = if (which == folders.size) FolderItem("folder-${System.currentTimeMillis()}", "Folder", mutableListOf())
                .also { folders.add(it) } else folders[which]
            if (app.key !in folder.appKeys) folder.appKeys.add(app.key)
            val pinned = prefs.pinned()
            pinned.remove(app.key)
            prefs.savePinned(pinned)
            prefs.saveFolders(folders)
            if (folder.id !in homeAdapter.values().map { it.key }) {
                homeAdapter.submit(homeAdapter.values() + HomeEntry(folder.id, folder = folder))
                persistHome()
            }
            refreshApps()
        }.show()
    }

    private fun openFolder(folder: FolderItem) {
        val content = LayoutInflater.from(this).inflate(R.layout.dialog_folder, null)
        val title = content.findViewById<EditText>(R.id.folder_title)
        title.setText(folder.title)
        val list = content.findViewById<RecyclerView>(R.id.folder_apps)
        var folderAdapter: DrawerAdapter? = null
        val adapter = DrawerAdapter(lifecycleScope, prefs, ::launchApp) { app, _ ->
            MaterialAlertDialogBuilder(this).setItems(arrayOf("Remove from folder", "App actions")) { _, which ->
                if (which == 0) {
                    folder.appKeys.remove(app.key)
                    if (folder.appKeys.size <= 1) {
                        folderDialog?.dismiss()
                        dissolveFolder(folder)
                    } else {
                        prefs.saveFolders(folders)
                        folderAdapter?.submit(folder.appKeys.mapNotNull(::findApp))
                        homeAdapter.notifyDataSetChanged()
                    }
                } else showContextMenu(app, list)
            }.show()
        }
        folderAdapter = adapter
        list.layoutManager = GridLayoutManager(this, 4)
        list.adapter = adapter
        adapter.submit(folder.appKeys.mapNotNull(::findApp))
        val dialog = MaterialAlertDialogBuilder(this).setView(content).setPositiveButton("Done") { _, _ ->
            folder.title = title.text.toString().ifBlank { "Folder" }
            prefs.saveFolders(folders)
            homeAdapter.notifyDataSetChanged()
        }.setNeutralButton("Dissolve") { _, _ -> dissolveFolder(folder) }.setNegativeButton("Cancel", null).create()
        folderDialog = dialog
        dialog.setOnDismissListener { folderDialog = null }
        dialog.show()
    }

    private fun dissolveFolder(folder: FolderItem) {
        folders.remove(folder)
        val keys = prefs.pinned()
        keys.addAll(folder.appKeys.filterNot { it in keys })
        prefs.savePinned(keys)
        prefs.saveFolders(folders)
        refreshApps()
    }

    private fun showFolderActions(folder: FolderItem) {
        MaterialAlertDialogBuilder(this).setTitle(folder.title)
            .setItems(arrayOf("Open", "Rename", "Dissolve")) { _, which ->
                when (which) {
                    0 -> openFolder(folder)
                    1 -> {
                        val input = EditText(this).apply { setText(folder.title) }
                        MaterialAlertDialogBuilder(this).setTitle("Rename folder").setView(input)
                            .setPositiveButton("Save") { _, _ ->
                                folder.title = input.text.toString().ifBlank { "Folder" }
                                prefs.saveFolders(folders)
                                homeAdapter.notifyDataSetChanged()
                            }.setNegativeButton("Cancel", null).show()
                    }
                    2 -> dissolveFolder(folder)
                }
            }.show()
    }

    private fun showEmptyMenu() {
        MaterialAlertDialogBuilder(this).setItems(arrayOf("Add Widget", "Launcher Settings")) { _, which ->
            if (which == 0) pickWidget() else openSettings()
        }.show()
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun openClock() {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(AlarmClock.ACTION_SET_ALARM))
            } catch (_: ActivityNotFoundException) {
                openSettings()
            } catch (_: SecurityException) {
                Toast.makeText(this, "Clock app cannot be opened", Toast.LENGTH_SHORT).show()
            }
        } catch (_: SecurityException) {
            Toast.makeText(this, "Clock app cannot be opened", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestGlobalAction(action: Int, description: String) {
        if (DotAccessibilityService.perform(action)) return
        MaterialAlertDialogBuilder(this).setTitle("Enable DotLauncher gestures")
            .setMessage("$description needs the DotLauncher accessibility service. On HyperOS, open App Info → ⋮ → Allow restricted settings first, then enable DotLauncher gestures.")
            .setPositiveButton("Accessibility settings") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }.setNegativeButton("Not now", null).show()
    }

    private fun openVault() {
        BiometricVaultHelper.authenticate(this, prefs, ::showHiddenApps, {
            val input = EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                hint = if (prefs.pinHash == null) "Create a 4-digit PIN" else "Enter 4-digit PIN"
            }
            MaterialAlertDialogBuilder(this).setTitle("Hidden Apps Vault").setView(input)
                .setPositiveButton("Continue") { _, _ ->
                    if (BiometricVaultHelper.verifyOrCreatePin(this, prefs, input.text.toString())) showHiddenApps()
                    else Toast.makeText(this, "PIN did not match", Toast.LENGTH_SHORT).show()
                }.setNegativeButton("Cancel", null).show()
        })
    }

    private fun showHiddenApps() {
        val hidden = prefs.hidden()
        val hiddenApps = appItems.filter { it.key in hidden }
        if (hiddenApps.isEmpty()) {
            Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this).setTitle("Hidden Apps")
            .setItems(hiddenApps.map { prefs.customLabel(it.key) ?: it.label }.toTypedArray()) { _, which ->
                val selected = hiddenApps[which]
                MaterialAlertDialogBuilder(this).setItems(arrayOf("Launch", "Unhide")) { _, action ->
                    if (action == 0) launchApp(selected) else {
                        hidden.remove(selected.key)
                        prefs.saveHidden(hidden)
                        filterDrawer()
                    }
                }.show()
            }.setNegativeButton("Close", null).show()
    }

    private fun pickWidget() {
        if (pendingWidgetId >= 0) return
        try {
            pendingWidgetId = widgetHost.allocateAppWidgetId()
            widgetPicker.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_PICK)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            )
        } catch (_: ActivityNotFoundException) {
            discardPendingWidget("This device does not provide a widget picker")
        } catch (_: SecurityException) {
            discardPendingWidget("The system denied widget access")
        } catch (_: IllegalStateException) {
            discardPendingWidget("Widgets are not available right now")
        }
    }

    private fun handleWidgetPicked(result: androidx.activity.result.ActivityResult) {
        if (pendingWidgetId < 0) return
        if (result.resultCode != RESULT_OK) {
            discardPendingWidget("No widget selected")
            return
        }
        val selectedId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            ?: pendingWidgetId
        if (selectedId != pendingWidgetId) {
            widgetHost.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = selectedId
        }
        val boundInfo = widgetManager.getAppWidgetInfo(pendingWidgetId)
        if (boundInfo != null) {
            completeWidgetSelection()
            return
        }
        val provider = result.data?.getParcelableExtra<ComponentName>(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER)
        if (provider == null) {
            discardPendingWidget("The widget picker did not return a provider. Try adding it again.")
            return
        }
        try {
            if (widgetManager.bindAppWidgetIdIfAllowed(pendingWidgetId, provider)) {
                completeWidgetSelection()
            } else {
                widgetBindRequest.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                )
            }
        } catch (_: ActivityNotFoundException) {
            discardPendingWidget("The system could not show widget permission")
        } catch (_: SecurityException) {
            discardPendingWidget("The system denied this widget")
        }
    }

    private fun completeWidgetSelection() {
        val id = pendingWidgetId
        if (id < 0) return
        val info = widgetManager.getAppWidgetInfo(id)
        if (info == null) {
            discardPendingWidget("The widget was not bound. Allow the system widget prompt and retry.")
            return
        }
        val configure = info.configure
        if (configure == null) {
            addWidget(id)
            pendingWidgetId = -1
            return
        }
        try {
            widgetConfiguration.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .setComponent(configure)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            )
        } catch (_: ActivityNotFoundException) {
            discardPendingWidget("The widget setup screen is unavailable")
        } catch (_: SecurityException) {
            discardPendingWidget("The widget setup screen was blocked")
        }
    }

    private fun discardPendingWidget(message: String) {
        if (pendingWidgetId >= 0) widgetHost.deleteAppWidgetId(pendingWidgetId)
        pendingWidgetId = -1
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun addWidget(id: Int) {
        val entries = prefs.widgets()
        if (entries.none { it.appWidgetId == id }) entries.add(WidgetEntry(id))
        prefs.saveWidgets(entries)
        renderWidgets()
    }

    private fun renderWidgets() {
        findViewById<View>(R.id.widget_scroll).layoutParams =
            findViewById<View>(R.id.widget_scroll).layoutParams.apply {
                height = dp(prefs.widgetViewportHeightDp)
            }
        val container = findViewById<LinearLayout>(R.id.widget_container)
        container.removeAllViews()
        val entries = prefs.widgets()
        entries.toList().forEach { entry ->
            val info = widgetManager.getAppWidgetInfo(entry.appWidgetId)
            if (info == null) {
                widgetHost.deleteAppWidgetId(entry.appWidgetId)
                entries.remove(entry)
                return@forEach
            }
            val hostView = widgetHost.createView(this, entry.appWidgetId, info)
            hostView.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (entry.heightDp * resources.displayMetrics.density).toInt()
            ).apply { bottomMargin = dp(8) }
            hostView.setOnLongClickListener { showWidgetActions(entry, hostView); true }
            container.addView(hostView)
        }
        prefs.saveWidgets(entries)
    }

    private fun showWidgetActions(entry: WidgetEntry, anchor: View) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_widget_actions, null)
        val buttons = view.findViewById<LinearLayout>(R.id.widget_action_buttons)
        val actions = listOf(
            "Resize Height (${entry.heightDp}dp)" to {
                val heights = arrayOf("120dp", "160dp", "200dp", "240dp", "300dp", "400dp")
                MaterialAlertDialogBuilder(this).setTitle("Widget height").setItems(heights) { _, i ->
                    entry.heightDp = heights[i].removeSuffix("dp").toInt()
                    prefs.saveWidgets(prefs.widgets())
                    renderWidgets()
                }.show()
            },
            "Move Up" to { moveWidget(entry, -1) },
            "Move Down" to { moveWidget(entry, 1) },
            "Reconfigure" to { reconfigureWidget(entry) },
            "Remove" to {
                prefs.saveWidgets(prefs.widgets().filterNot { it.appWidgetId == entry.appWidgetId })
                widgetHost.deleteAppWidgetId(entry.appWidgetId)
                renderWidgets()
            }
        )
        actions.forEach { (label, callback) ->
            buttons.addView(TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(getColor(R.color.primary_text))
                setPadding(12, 14, 12, 14)
                setOnClickListener { callback() }
            })
        }
        MaterialAlertDialogBuilder(this).setView(view).setNegativeButton("Close", null).show()
    }

    private fun moveWidget(entry: WidgetEntry, delta: Int) {
        val entries = prefs.widgets()
        val from = entries.indexOfFirst { it.appWidgetId == entry.appWidgetId }
        val to = (from + delta).coerceIn(0, entries.lastIndex)
        if (from >= 0 && to in entries.indices) {
            val value = entries.removeAt(from)
            entries.add(to, value)
            prefs.saveWidgets(entries)
            renderWidgets()
        }
    }

    private fun reconfigureWidget(entry: WidgetEntry) {
        val info = widgetManager.getAppWidgetInfo(entry.appWidgetId)
        val component = info?.configure
        if (component == null) {
            Toast.makeText(this, "This widget has no configuration screen", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(component)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, entry.appWidgetId))
        } catch (_: SecurityException) {
            Toast.makeText(this, "Widget configuration is not available", Toast.LENGTH_SHORT).show()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Widget configuration is not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun persistHome() {
        prefs.savePinned(homeAdapter.values().filterNot { it.isFolder }.mapNotNull { it.appKey })
        prefs.saveFolders(folders)
    }

    private fun findApp(key: String): AppItem? = appItems.firstOrNull { it.key == key }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val WIDGET_HOST_ID = 0xD071
        private const val STATE_PENDING_WIDGET_ID = "pending_widget_id"
    }
}
