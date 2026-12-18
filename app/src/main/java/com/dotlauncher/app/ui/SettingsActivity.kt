package com.dotlauncher.app.ui

import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.dotlauncher.app.DotLauncherApp
import com.dotlauncher.app.R
import com.dotlauncher.app.data.BackupManager
import com.dotlauncher.app.data.AppRepository
import com.dotlauncher.app.data.LauncherPrefs
import com.dotlauncher.app.model.AppItem
import com.dotlauncher.app.service.DotAccessibilityService
import com.dotlauncher.app.util.BiometricVaultHelper
import com.dotlauncher.app.util.TypefaceHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.launch
import java.util.Locale

class SettingsActivity : AppCompatActivity() {
    private lateinit var prefs: LauncherPrefs
    private lateinit var content: LinearLayout
    private val backupManager by lazy { BackupManager(this, prefs) }

    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) lifecycleScope.launch {
            runCatching { backupManager.write(uri) }
                .onSuccess { toast("Backup exported") }
                .onFailure { toast("Export failed: ${it.message}") }
        }
    }
    private val importBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch {
            runCatching { backupManager.read(uri) }
                .onSuccess { toast("Backup imported. Reopen the launcher to apply all layout changes.") }
                .onFailure { toast("Import failed: ${it.message}") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContentView(R.layout.activity_settings)
        prefs = (application as DotLauncherApp).launcherPrefs
        content = findViewById(R.id.settings_content)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settings_scroll)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left + dp(20), top = bars.top + dp(12),
                right = bars.right + dp(20), bottom = bars.bottom + dp(20))
            insets
        }
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized) buildSettings()
    }

    private fun buildSettings() {
        content.removeAllViews()
        content.addView(text("DOT / CONTROL", 24, true).apply {
            typeface = TypefaceHelper.dot(this@SettingsActivity)
            letterSpacing = 0.06f
            setPadding(0, 0, 0, dp(4))
        })
        content.addView(text("A considered home, arranged your way.", 14, false).apply {
            setPadding(0, 0, 0, dp(18))
        })

        section("Default Launcher")
        val roleHeld = if (android.os.Build.VERSION.SDK_INT >= 29) {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        } else false
        content.addView(info(if (roleHeld) "Default Home: DotLauncher" else "DotLauncher is not the default Home app"))
        content.addView(button(if (roleHeld) "Default Home is active" else "Set as Default Home") { requestHomeRole() })

        section("Layout")
        content.addView(stepper("Home grid columns", prefs.columns, 3, 5) { prefs.columns = it })
        content.addView(stepper("Visible home rows", prefs.rows, 4, 6) { prefs.rows = it })
        content.addView(stepper("Dock slots", prefs.dockSlots, 4, 5) { prefs.dockSlots = it })
        content.addView(text("Widget area height  ${prefs.widgetViewportHeightDp}dp", 14, false))
        val widgetHeight = SeekBar(this).apply {
            max = 260
            progress = prefs.widgetViewportHeightDp - 140
            progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent))
            thumbTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.primary_text))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) prefs.widgetViewportHeightDp = 140 + progress
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        content.addView(widgetHeight)
        content.addView(info("Adjust the space reserved for widgets on Home. Add and resize individual widgets from Home."))
        content.addView(toggle("Show Home icon labels", prefs.showHomeLabels) { prefs.showHomeLabels = it })
        content.addView(toggle("Show Drawer icon labels", prefs.showDrawerLabels) { prefs.showDrawerLabels = it })
        content.addView(text("Icon size  ${prefs.iconSizeDp}dp", 14, false))
        val iconSize = SeekBar(this).apply {
            max = 36
            progress = prefs.iconSizeDp - 40
            progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent))
            thumbTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.primary_text))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) prefs.iconSizeDp = 40 + progress
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        content.addView(iconSize)

        section("Icons & Visuals")
        content.addView(toggle("Monochrome / Nothing icon style", prefs.monochrome) { prefs.monochrome = it })
        content.addView(text("Grayscale contrast  ${"%.1f".format(prefs.contrast)}", 14, false))
        val seek = SeekBar(this).apply {
            max = 80
            progress = ((prefs.contrast - 0.8f) * 100).toInt().coerceIn(0, max)
            progressTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent))
            thumbTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.primary_text))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) prefs.contrast = 0.8f + progress / 100f
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        content.addView(seek)
        content.addView(button("Choose Icon Pack") { chooseIconPack() })
        content.addView(info("Dot-matrix font: ${if (TypefaceHelper.hasDotFont(this)) "Doto detected" else "Monospace fallback"}"))
        content.addView(info(getString(R.string.dot_font_note)))

        section("Behavior & Privacy")
        content.addView(toggle("Auto-open keyboard in App Drawer", prefs.autoKeyboard) { prefs.autoKeyboard = it })
        content.addView(toggle("Swipe down opens notifications", prefs.swipeDownNotifications) { prefs.swipeDownNotifications = it })
        content.addView(toggle("Double-tap empty Home to lock", prefs.doubleTapLock) { prefs.doubleTapLock = it })
        content.addView(button("Manage Hidden Apps Vault") { manageVault() })

        section("Backup & Restore")
        content.addView(button("Export launcher backup (JSON)") { createBackup.launch("dotlauncher-backup.json") })
        content.addView(button("Copy backup to clipboard") { copyBackup() })
        content.addView(button("Import backup from file") { importBackup.launch(arrayOf("application/json", "text/*")) })
        content.addView(button("Paste backup JSON") { pasteBackup() })

        section("Permissions & HyperOS Setup")
        content.addView(permissionRow("Accessibility gestures", accessibilityEnabled(),
            "On HyperOS, tap App Info → ⋮ → Allow restricted settings first.") {
            startSetting(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(permissionRow("Notification access", notificationAccessEnabled(),
            "Allows notification dots and app notification previews.") {
            startSetting(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        content.addView(button("App Info / Autostart / Battery Saver (set No restrictions)") {
            startSetting(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        content.addView(text("HyperOS may add its own Autostart and Battery Saver controls under App Info. Select No restrictions for reliable widget and notification updates.", 13, false))
    }

    private fun section(title: String) {
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(24), 0, dp(10))
        }
        heading.addView(View(this).apply {
            setBackgroundResource(R.drawable.bg_dot)
        }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(10) })
        heading.addView(text(title.uppercase(Locale.getDefault()), 12, true).apply {
            typeface = TypefaceHelper.dot(this@SettingsActivity)
            letterSpacing = 0.08f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(View(this).apply {
            setBackgroundColor(getColor(R.color.border))
        }, LinearLayout.LayoutParams(dp(46), dp(1)))
        content.addView(heading)
    }

    private fun info(value: String): View = text(value, 14, false).apply {
        setPadding(dp(4), dp(7), dp(4), dp(7))
    }

    private fun text(value: String, size: Int, strong: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(getColor(if (strong) R.color.primary_text else R.color.secondary_text))
            if (strong) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun button(label: String, callback: () -> Unit): Button =
        MaterialButton(this).apply {
            text = label
            isAllCaps = false
            setTextColor(getColor(R.color.primary_text))
            backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.surface))
            strokeColor = android.content.res.ColorStateList.valueOf(getColor(R.color.border))
            strokeWidth = dp(1)
            cornerRadius = dp(18)
            insetTop = 0
            insetBottom = 0
            minHeight = dp(48)
            setOnClickListener { callback() }
        }

    private fun toggle(label: String, checked: Boolean, callback: (Boolean) -> Unit): SwitchMaterial =
        SwitchMaterial(this).apply {
            text = label
            isChecked = checked
            setTextColor(getColor(R.color.primary_text))
            setOnCheckedChangeListener { _, value -> callback(value) }
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun stepper(label: String, value: Int, min: Int, max: Int, callback: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        row.addView(text(label, 14, false), LinearLayout.LayoutParams(0, dp(48), 1f))
        val valueView = text(value.toString(), 15, true).apply {
            gravity = android.view.Gravity.CENTER
            minWidth = dp(36)
            typeface = TypefaceHelper.dot(this@SettingsActivity)
        }
        row.addView(button("−") {
            val next = (valueView.text.toString().toInt() - 1).coerceAtLeast(min)
            valueView.text = next.toString()
            callback(next)
        }.apply { minWidth = dp(44); textSize = 18f })
        row.addView(valueView)
        row.addView(button("+") {
            val next = (valueView.text.toString().toInt() + 1).coerceAtMost(max)
            valueView.text = next.toString()
            callback(next)
        }.apply { minWidth = dp(44); textSize = 18f })
        return row
    }

    private fun permissionRow(title: String, enabled: Boolean, note: String, onClick: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundResource(R.drawable.bg_card)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        card.addView(text("$title · ${if (enabled) "Enabled" else "Disabled"}", 15, true))
        card.addView(text(note, 12, false).apply { setPadding(0, dp(4), 0, 0) })
        card.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        return card
    }

    private fun requestHomeRole() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                startActivity(getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME))
            } else {
                startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            }
        } catch (_: ActivityNotFoundException) {
            startSetting(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: SecurityException) {
            startSetting(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }

    private fun chooseIconPack() {
        val packs = linkedMapOf<String, String?>("System Default" to null)
        listOf("com.novalauncher.THEME", "org.adw.launcher.THEMES").forEach { action ->
            val intent = Intent(action)
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0).forEach { info ->
                val appName = info.loadLabel(packageManager).toString()
                packs.putIfAbsent(appName, info.activityInfo.packageName)
            }
        }
        val names = packs.keys.toTypedArray()
        MaterialAlertDialogBuilder(this).setTitle("Icon Pack")
            .setItems(names) { _, which ->
                prefs.iconPack = packs[names[which]]
                Toast.makeText(this, "Icon pack updated", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun manageVault() {
        BiometricVaultHelper.authenticate(this, prefs, ::showHiddenApps, {
            val input = android.widget.EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                hint = if (prefs.pinHash == null) "Create 4-digit PIN" else "Enter 4-digit PIN"
            }
            MaterialAlertDialogBuilder(this).setTitle("Hidden Apps Vault").setView(input)
                .setPositiveButton("Continue") { _, _ ->
                    if (BiometricVaultHelper.verifyOrCreatePin(this, prefs, input.text.toString())) showHiddenApps()
                    else toast("PIN did not match")
                }.setNegativeButton("Cancel", null).show()
        })
    }

    private fun showHiddenApps() {
        lifecycleScope.launch {
            val hiddenApps = AppRepository(this@SettingsActivity).loadApps().filter { it.key in prefs.hidden() }
            if (hiddenApps.isEmpty()) {
                toast("No hidden apps")
                return@launch
            }
            MaterialAlertDialogBuilder(this@SettingsActivity).setTitle("Hidden Apps")
                .setItems(hiddenApps.map { prefs.customLabel(it.key) ?: it.label }.toTypedArray()) { _, index ->
                    val app = hiddenApps[index]
                    MaterialAlertDialogBuilder(this@SettingsActivity)
                        .setItems(arrayOf("Launch", "Unhide")) { _, action ->
                            if (action == 0) launchHiddenApp(app) else {
                                prefs.saveHidden(prefs.hidden().apply { remove(app.key) })
                            }
                        }.show()
                }.setNegativeButton("Close", null).show()
        }
    }

    private fun launchHiddenApp(app: AppItem) {
        try {
            getSystemService(android.content.pm.LauncherApps::class.java)
                .startMainActivity(app.componentName, app.user, null, null)
        } catch (_: SecurityException) {
            toast("This profile does not allow launching this app")
        } catch (_: ActivityNotFoundException) {
            toast("App is no longer available")
        }
    }

    private fun copyBackup() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("DotLauncher backup", prefs.exportJson()))
        toast("Backup copied to clipboard")
    }

    private fun pasteBackup() {
        val input = android.widget.EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                ?.getItemAt(0)?.coerceToText(this@SettingsActivity)?.let { setText(it) }
            minLines = 5
        }
        MaterialAlertDialogBuilder(this).setTitle("Paste backup JSON").setView(input)
            .setPositiveButton("Import") { _, _ ->
                runCatching { prefs.importJson(input.text.toString()) }
                    .onSuccess { toast("Backup imported. Reopen the launcher to apply all layout changes.") }
                    .onFailure { toast("Invalid backup: ${it.message}") }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun accessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return enabled.contains("$packageName/${DotAccessibilityService::class.java.name}", true)
    }

    private fun notificationAccessEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
        return enabled.contains(packageName, true)
    }

    private fun startSetting(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            toast("This settings screen is unavailable on this device")
        } catch (_: SecurityException) {
            toast("Access to this settings screen was denied")
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
