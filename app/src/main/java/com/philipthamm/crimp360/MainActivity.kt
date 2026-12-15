package com.philipthamm.crimp360

import android.app.Activity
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
import android.view.MotionEvent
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
    internal var activeWheel: ExerciseNumberField? = null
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
        if (displayedBoard) {
            val home = screen == Screen.HOME
            if (home) board.show(Position.SHORT, home = true)
            board.setActive(true, playHomeIntro = home)
        }
        if (workout == null) AppUpdates.resumeAfterPermission(this)
        workoutScreen?.resumeTicks()
    }

    override fun onPause() {
        activeWheel?.lock()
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

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            activeWheel?.let { if (!it.contains(event)) it.lock() }
        }
        return super.dispatchTouchEvent(event)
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
        activeWheel = null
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
                updateButton = headerIcon(R.drawable.ic_github, "About Crimp360", ::showAbout)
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
                    addView(button(selected.name, action = ::choosePlan).apply {
                        gravity = Gravity.CENTER
                        maxWidth = dp(320)
                        isSingleLine = true
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setTextColor(PAPER)
                        padding(14, 0)
                        val indicator = requireNotNull(getDrawable(R.drawable.ic_expand)).mutate().apply { setTint(PAPER) }
                        setCompoundDrawablesRelativeWithIntrinsicBounds(indicator, null, null, null)
                        compoundDrawablePadding = dp(10)
                        contentDescription = "Select plan. ${selected.name}"
                    }, LinearLayout.LayoutParams(-2, dp(48)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(8)
                    })
                    val diameter = (resources.configuration.screenHeightDp / 4).coerceIn(64, 148)
                    addView(FrameLayout(this@MainActivity).apply {
                        addView(ProgressRing(this@MainActivity, 6).apply { update(1f, accentColor) },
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
                    addView(roundIconButton(R.drawable.ic_plans, "Plans", action = ::showPlans))
                    addView(View(this@MainActivity), LinearLayout.LayoutParams(0, 0, 1f))
                    addView(roundIconButton(R.drawable.ic_history, "History", action = ::showHistory))
                })
            })
        }
        refreshUpdateBadge()
    }

    private fun choosePlan() {
        val plans = library.plans
        val checked = plans.indexOfFirst { it.id == library.lastPlan }.coerceAtLeast(0)
        choose("Training plan", R.drawable.ic_plans, plans.map(Plan::name), checked) { index ->
            if (save(library.copy(lastPlan = plans[index].id))) showHome()
        }
    }

    internal fun showSettings() {
        render(Screen.SETTINGS, "Settings", ::showHome) {
            scrollBody {
                addView(settingsRow(R.drawable.ic_sound, Switch(this@MainActivity).apply {
                    setText(R.string.countdown_sound)
                    setTextColor(PAPER)
                    textSize = 17f
                    minHeight = dp(52)
                    isChecked = settings.getBoolean("sound", true)
                    setOnCheckedChangeListener { _, value -> settings.edit().putBoolean("sound", value).apply() }
                }).apply { padding(8, 0) })
                addView(actionRow("App updates", "Version ${BuildConfig.VERSION_NAME}", R.drawable.ic_update) {
                    AppUpdates.show(this@MainActivity)
                })
                addView(actionRow("Update channel", AppUpdates.channel(this@MainActivity).label, R.drawable.ic_channel,
                    ::chooseUpdateChannel))
                if (failure == null) {
                    addView(actionRow("Import JSON", icon = R.drawable.ic_import, action = ::openImport))
                    addView(actionRow("Export plans and history", icon = R.drawable.ic_export) { export(null) })
                }
            }
        }
    }

    private fun chooseUpdateChannel() {
        val channels = UpdateChannel.entries
        val current = AppUpdates.channel(this)
        choose("Update channel", R.drawable.ic_channel, channels.map(UpdateChannel::label), current.ordinal) { index ->
            val selected = channels[index]
            if (selected != current) {
                AppUpdates.setChannel(this, selected)
                showSettings()
                scope.launch { AppUpdates.checkOnOpen(this@MainActivity) }
            }
        }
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

    internal fun actionRow(label: String, detail: String? = null, icon: Int? = null, action: () -> Unit): LinearLayout {
        val labels = column().apply {
            addView(text(label, 17f))
            if (detail != null) addView(text(detail, 14f, MUTED))
        }
        return (if (icon == null) labels else settingsRow(icon, labels)).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(if (detail == null) 50 else 64)
            padding(8, 8)
            background = ripple(BG, 8)
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    internal fun settingsRow(icon: Int, item: View) = line().apply {
        addView(ImageView(this@MainActivity).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(accentColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(24), dp(24)))
        addView(item, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
    }

    internal fun button(label: String, primary: Boolean = false, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            minHeight = dp(if (primary) 52 else 48)
            val disabled = intArrayOf(-android.R.attr.state_enabled)
            setTextColor(ColorStateList(arrayOf(disabled, intArrayOf()), intArrayOf(MUTED, if (primary) BG else accentColor)))
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(disabled, panel(PANEL, if (primary) 24 else 16))
                addState(intArrayOf(), if (primary) ripple(accentColor, 24) else ripple(PANEL, 16))
            }
            setOnClickListener { action() }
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
            if (version == null) "About Crimp360" else "About Crimp360, update $version available"
    }

    private fun showAbout() {
        val dialog = AppDialog(this, "About Crimp360", R.drawable.ic_info)
        dialog.info("Version", BuildConfig.VERSION_NAME, R.drawable.ic_update)
        dialog.info("Author", "Philip Thamm", R.drawable.ic_author)
        dialog.info("License", "GPL v3 · Paid license available for proprietary distribution", R.drawable.ic_license)
        dialog.info("GitHub repository", "philipthamm/Crimp360", R.drawable.ic_github, ::openGitHub)
        AppUpdates.availableVersion(this)?.let { version ->
            dialog.action("View update $version", R.drawable.ic_update) { AppUpdates.show(this) }
        }
        dialog.closeButton()
        dialog.show()
    }

    private fun openGitHub() {
        val uri = android.net.Uri.parse(REPOSITORY)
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
            Screen.WORKOUT -> endWorkout()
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
