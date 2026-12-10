package com.philipthamm.crimp360

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal enum class Screen { HOME, PLANS, EDITOR, EXERCISE, WORKOUT, HISTORY, DETAILS, STATS, SUMMARY, SETTINGS }

class MainActivity : Activity() {
    internal val now: Long get() = SystemClock.elapsedRealtime()
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    internal val store by lazy { LibraryStore(filesDir) }
    internal val board by lazy { BoardView(this) }
    internal val cue = Cues()
    internal lateinit var library: Library
    internal var draft: Plan? = null
    internal var editorIndex = 0
    internal var workout: Workout? = null
    internal var workoutScreen: WorkoutScreen? = null
    internal var historyDate: java.time.LocalDate? = null
    internal var historyMonth: java.time.YearMonth? = null
    internal var pendingExport: String? = null
    internal var failure: String? = null
    private var screen = Screen.HOME
    private var displayedBoard = false
    private var updateButton: ImageButton? = null
    private var badge: View? = null
    private val updateListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refreshUpdateBadge()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingExport = savedInstanceState?.getString("pendingExport")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::back)
        try {
            library = store.load()
            val interrupted = store.interrupted()
            if (interrupted != null) {
                if (library.history.none { it.id == interrupted.id }) {
                    val updated = library.copy(history = library.history + interrupted.copy(finished = false))
                    store.save(updated)
                    library = updated
                }
                store.clearCheckpoint()
            }
        } catch (_: Exception) {
            failure = "The saved training data could not be opened."
            library = Library(emptyList())
        }
        showHome()
        AppUpdates.prefs(this).registerOnSharedPreferenceChangeListener(updateListener)
        AppUpdates.schedule(this)
        scope.launch { AppUpdates.checkOnOpen(this@MainActivity) }
        openUpdateIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingExport", pendingExport)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openUpdateIntent(intent)
    }

    private fun openUpdateIntent(intent: Intent) {
        if (intent.getBooleanExtra(AppUpdates.OPEN_UPDATE, false) && workout == null) AppUpdates.show(this)
        intent.removeExtra(AppUpdates.OPEN_UPDATE)
    }

    override fun onResume() {
        super.onResume()
        if (displayedBoard) board.setActive(true)
        if (workout == null) AppUpdates.resumeAfterPermission(this)
        workoutScreen?.resumeTicks()
    }

    override fun onPause() {
        workout?.let {
            it.pause(now, interrupted = true)
            checkpoint(it)
            workoutScreen?.close()
            workoutScreen?.paint()
        }
        cue.stop()
        if (displayedBoard) board.setActive(false)
        super.onPause()
    }

    override fun onDestroy() {
        AppUpdates.prefs(this).unregisterOnSharedPreferenceChangeListener(updateListener)
        if (workout != null) AppUpdates.releaseWorkout(this)
        workoutScreen?.close()
        if (displayedBoard || board.parent != null) (board.parent as? ViewGroup)?.removeView(board)
        board.destroy()
        cue.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        when (screen) {
            Screen.HOME -> showHome()
            Screen.EDITOR -> showEditor()
            Screen.WORKOUT -> showWorkout()
            else -> Unit
        }
    }

    internal fun render(
        view: Screen, title: String?, back: (() -> Unit)? = null, useBoard: Boolean = false,
        actions: (LinearLayout.() -> Unit)? = null, content: LinearLayout.() -> Unit,
    ) {
        if (displayedBoard && !useBoard) board.setActive(false)
        displayedBoard = useBoard
        screen = view
        updateButton = null
        badge = null
        val root = column().apply { setBackgroundColor(BG) }
        root.setOnApplyWindowInsetsListener { target, insets ->
            val system = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime())
            target.setPadding(system.left, system.top, system.right, maxOf(system.bottom, keyboard.bottom))
            insets
        }
        if (title != null) root.addView(line().apply {
            setPadding(dp(20), dp(16), dp(20), 0)
            if (back != null) {
                addView(iconButton(R.drawable.ic_back, "Back", back))
            }
            addView(text(title, if (view == Screen.HOME) 29f else 24f, bold = true).apply {
                if (back != null) setPadding(dp(14), 0, 0, 0)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(0, -2, 1f))
            actions?.invoke(this)
        }, LinearLayout.LayoutParams(-1, -2))
        root.content()
        setContentView(root)
        root.requestApplyInsets()
        if (useBoard) board.setActive(true)
    }

    internal fun attachBoard(parent: ViewGroup, width: Int = -1, height: Int = -1, weight: Float = 0f) {
        (board.parent as? ViewGroup)?.removeView(board)
        parent.addView(board, LinearLayout.LayoutParams(width, height, weight))
    }

    internal val wide: Boolean get() = resources.configuration.screenWidthDp >= 620 &&
        resources.configuration.screenWidthDp > resources.configuration.screenHeightDp

    internal fun showHome() {
        val selected = library.plans.find { it.id == library.lastPlan } ?: library.plans.firstOrNull()
        board.show(Position.SHORT, home = true)
        render(Screen.HOME, "Crimp360", useBoard = true, actions = {
            addView(headerIcon(R.drawable.ic_settings, "Settings", ::showSettings))
            addView(FrameLayout(this@MainActivity).apply {
                updateButton = headerIcon(R.drawable.ic_github, "GitHub repository", ::openGitHub)
                addView(updateButton, FrameLayout.LayoutParams(-1, -1))
                badge = View(this@MainActivity).apply {
                    background = panel(BADGE_GREEN, 5)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(badge, FrameLayout.LayoutParams(dp(9), dp(9), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(7)
                    marginEnd = dp(7)
                })
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        }) {
            val model = this
            attachBoard(model, height = 0, weight = 1f)
            if (failure != null) addView(text(requireNotNull(failure), 15f, RED).apply { padding(18, 8) })
            addView(column().apply {
                setPadding(dp(20), 0, dp(20), dp(14))
                if (selected != null && failure == null) {
                    addView(homeButton(selected.name, R.drawable.ic_expand, ::choosePlan).apply {
                        gravity = Gravity.CENTER
                        maxWidth = dp(320)
                        contentDescription = "Select plan. ${selected.name}"
                    }, LinearLayout.LayoutParams(-2, dp(48)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(8)
                    })
                    val diameter = (resources.configuration.screenHeightDp / 4).coerceIn(64, 148)
                    addView(FrameLayout(this@MainActivity).apply {
                        addView(ProgressRing(this@MainActivity, 6).apply { update(1f, MINT) },
                            FrameLayout.LayoutParams(-1, -1))
                        addView(iconButton(R.drawable.ic_play, "Start ${selected.name}") { start(selected) }.apply {
                            background = ripple(Color.TRANSPARENT, diameter / 2)
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            val inset = (diameter - 48) / 2
                            padding(inset, inset)
                        }, FrameLayout.LayoutParams(-1, -1))
                    }, LinearLayout.LayoutParams(dp(diameter), dp(diameter)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(12)
                    })
                }
                addView(line().apply {
                    addView(homeButton("Plans", R.drawable.ic_plans, ::showPlans), LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        marginEnd = dp(8)
                    })
                    addView(homeButton("History", R.drawable.ic_history, ::showHistory), LinearLayout.LayoutParams(0, dp(48), 1f))
                })
            })
        }
        refreshUpdateBadge()
    }

    private fun choosePlan() {
        val plans = library.plans
        val checked = plans.indexOfFirst { it.id == library.lastPlan }.coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle("Training plan")
            .setSingleChoiceItems(plans.map(Plan::name).toTypedArray(), checked) { dialog, index ->
                if (save(library.copy(lastPlan = plans[index].id))) showHome()
                dialog.dismiss()
            }.setNegativeButton("Cancel", null).show()
    }

    internal fun showSettings() {
        render(Screen.SETTINGS, "Settings", ::showHome) {
            scrollBody {
                addView(Switch(this@MainActivity).apply {
                    setText(R.string.countdown_sound)
                    minHeight = dp(52)
                    isChecked = settings.getBoolean("sound", true)
                    setOnCheckedChangeListener { _, value -> settings.edit().putBoolean("sound", value).apply() }
                })
                addView(actionRow("App updates", "Version ${BuildConfig.VERSION_NAME}") { AppUpdates.show(this@MainActivity) })
                addView(actionRow("Update channel", AppUpdates.channel(this@MainActivity).label, action = ::chooseUpdateChannel))
                if (failure == null) {
                    addView(actionRow("Import JSON", action = ::openImport))
                    addView(actionRow("Export plans and history") { export(null) })
                }
            }
        }
    }

    private fun chooseUpdateChannel() {
        val channels = UpdateChannel.entries
        val current = AppUpdates.channel(this)
        AlertDialog.Builder(this).setTitle("Update channel")
            .setSingleChoiceItems(channels.map(UpdateChannel::label).toTypedArray(), current.ordinal) { dialog, index ->
                val selected = channels[index]
                dialog.dismiss()
                if (selected != current) {
                    AppUpdates.setChannel(this, selected)
                    showSettings()
                    scope.launch { AppUpdates.checkOnOpen(this@MainActivity) }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    internal fun save(next: Library): Boolean {
        if (failure != null) return false
        return try {
            store.save(next)
            library = next
            true
        } catch (_: Exception) {
            toast("Training data could not be saved.")
            false
        }
    }

    internal fun checkpoint(item: Workout): Boolean = try {
        store.checkpoint(item.snapshot())
        true
    } catch (_: Exception) {
        false
    }

    internal fun LinearLayout.scrollBody(content: LinearLayout.() -> Unit) {
        val inner = column().apply { padding(16, 8); content() }
        addView(ScrollView(this@MainActivity).apply {
            isFillViewport = true
            addView(inner)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    internal fun actionRow(label: String, detail: String? = null, action: () -> Unit): LinearLayout = column().apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(if (detail == null) 50 else 64)
        padding(8, 8)
        background = ripple(BG, 8)
        isFocusable = true
        setOnClickListener { action() }
        addView(text(label, 17f))
        if (detail != null) addView(text(detail, 14f, MUTED))
    }

    internal fun button(label: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            minHeight = dp(if (primary) 52 else 48)
            val disabled = intArrayOf(-android.R.attr.state_enabled)
            setTextColor(ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(MUTED, if (primary) BG else MINT)))
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(disabled, panel(PANEL, if (primary) 24 else 16))
                addState(intArrayOf(), if (primary) ripple(MINT, 24) else ripple(PANEL, 16))
            }
            setOnClickListener { action() }
        }

    private fun homeButton(label: String, icon: Int, action: () -> Unit) = button(label, action = action).apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        isSingleLine = true
        ellipsize = android.text.TextUtils.TruncateAt.END
        padding(14, 0)
        val symbol = requireNotNull(getDrawable(icon)).mutate().apply { setTint(MINT) }
        setCompoundDrawablesRelativeWithIntrinsicBounds(symbol, null, null, null)
        compoundDrawablePadding = dp(10)
    }

    private fun headerIcon(icon: Int, label: String, action: () -> Unit): ImageButton =
        iconButton(icon, label, action).apply {
            imageTintList = ColorStateList.valueOf(MUTED)
            scaleType = ImageView.ScaleType.FIT_CENTER
            padding(12, 12)
            val backgroundValue = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, backgroundValue, true)
            setBackgroundResource(backgroundValue.resourceId)
        }

    private fun refreshUpdateBadge() {
        val version = AppUpdates.availableVersion(this)
        badge?.visibility = if (version == null) View.GONE else View.VISIBLE
        updateButton?.contentDescription =
            if (version == null) "GitHub repository" else "Open version $version on GitHub"
    }

    private fun openGitHub() {
        val version = AppUpdates.availableVersion(this)
        val uri = android.net.Uri.parse(if (version == null) REPOSITORY else "$RELEASES/tag/v$version")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            toast("No app can open the GitHub link.")
        }
    }

    private fun back() {
        when (screen) {
            Screen.HOME -> finish()
            Screen.PLANS, Screen.HISTORY, Screen.SETTINGS, Screen.SUMMARY -> showHome()
            Screen.EDITOR -> leaveEditor()
            Screen.EXERCISE -> showEditor()
            Screen.WORKOUT -> requestStop()
            Screen.DETAILS, Screen.STATS -> showHistory()
        }
    }

    internal fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    @Deprecated("Uses Android's document picker.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        handleDocumentResult(requestCode, resultCode, data?.data)
    }
}
