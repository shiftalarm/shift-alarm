package com.shiftalarm.app

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.media.RingtoneManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import android.text.TextUtils
import kotlin.math.abs
import android.widget.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var store: ShiftScheduleStore
    private lateinit var patternAssignments: PatternAssignmentStore
    private var activePattern = ShiftPattern.ONE
    private var editingPattern: ShiftPattern? = null
    private var editingPatternMonth: YearMonth? = null
    private var patternMonth = YearMonth.now()
    private var summaryMonth = YearMonth.now()
    private var cachedActiveEntries: List<ScheduleEntry>? = null
    private lateinit var scheduler: AlarmScheduler
    private lateinit var alarmPreferences: AlarmPreferences
    private lateinit var content: LinearLayout
    private lateinit var bottomNavigation: LinearLayout
    private lateinit var monthLabel: TextView
    private lateinit var calendarGrid: GridLayout
    private lateinit var selectedDateLabel: TextView
    private lateinit var shiftSpinner: Spinner
    private lateinit var upcomingText: TextView
    private lateinit var scheduleSummary: TextView

    private var selectedDate = LocalDate.now()
    private var displayedMonth = YearMonth.now()
    private var darkMode = true
    private var accentIndex = 0
    private var wallpaperIndex = 0
    private var currentTab = "home"
    private var language = "id"

    private val accents = listOf(
        Color.rgb(36, 190, 220),   // Ocean
        Color.rgb(94, 132, 255),  // Royal blue
        Color.rgb(55, 190, 145),  // Emerald
        Color.rgb(184, 125, 255), // Violet
        Color.rgb(244, 132, 95),  // Coral
        Color.rgb(232, 177, 74),  // Amber
        Color.rgb(225, 96, 145),  // Rose
        Color.rgb(117, 174, 112), // Sage
        Color.rgb(89, 156, 190),  // Sky
        Color.rgb(174, 146, 111), // Sand
        Color.rgb(38, 166, 154),  // Teal
        Color.rgb(220, 74, 91),   // Crimson
        Color.rgb(126, 145, 166), // Slate
        Color.rgb(124, 200, 165)  // Mint
    )

    private val wallpaperColors = listOf(
        Color.rgb(9, 17, 31), Color.rgb(15, 28, 48), Color.rgb(25, 31, 53),
        Color.rgb(28, 38, 48), Color.rgb(37, 29, 45), Color.rgb(241, 245, 250),
        Color.rgb(233, 241, 248), Color.rgb(245, 240, 231), Color.rgb(238, 243, 237),
        Color.rgb(246, 237, 240)
    )
    private val wallpaperNames = listOf(
        "Midnight", "Deep Ocean", "Indigo Night", "Forest Night", "Plum Night",
        "Cloud", "Ice", "Warm Sand", "Sage Mist", "Soft Rose"
    )
    private val backgroundColor: Int
        get() = wallpaperColors[wallpaperIndex.coerceIn(0, wallpaperColors.lastIndex)]
    private val cardColor: Int
        get() = if (darkMode) Color.rgb(20, 32, 51) else Color.WHITE
    private val primaryText: Int
        get() = if (darkMode) Color.rgb(242, 247, 255) else Color.rgb(24, 38, 58)
    private val secondaryText: Int
        get() = if (darkMode) Color.rgb(157, 176, 201) else Color.rgb(103, 119, 141)
    private val accent: Int
        get() = accents[accentIndex]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val patternPrefs = getSharedPreferences("shift_alarm_pattern", MODE_PRIVATE)
        activePattern = ShiftPattern.fromId(patternPrefs.getString("active_pattern", ShiftPattern.ONE.id))
        patternAssignments = PatternAssignmentStore(this)
        patternAssignments.migrateLegacyData(
            ShiftScheduleStore(this, ShiftPattern.ONE).getAllShifts(),
            ShiftScheduleStore(this, ShiftPattern.TWO).getAllShifts(),
            activePattern
        )
        patternMonth = YearMonth.from(selectedDate)
        refreshPatternContext(selectedDate)
        val prefs = getSharedPreferences("shift_alarm_appearance", MODE_PRIVATE)
        darkMode = prefs.getBoolean("dark_mode", true)
        accentIndex = prefs.getInt("accent_index", 0).coerceIn(accents.indices)
        wallpaperIndex = prefs.getInt("wallpaper_index", if (darkMode) 0 else 5).coerceIn(wallpaperColors.indices)
        language = prefs.getString("language", "id") ?: "id"
        showPremiumSplash()
        Handler(Looper.getMainLooper()).postDelayed({
            buildDashboard()
            requestNotificationPermission()
        }, 900)
    }

    private fun showPremiumSplash() {
        val splash = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(backgroundColor)
        }
        val mark = TextView(this).apply {
            text = "SA"
            textSize = 38f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(accent, 26)
            elevation = dp(8).toFloat()
        }
        splash.addView(mark, LinearLayout.LayoutParams(dp(88), dp(88)))
        splash.addView(label("SHIFT ALARM", 25f, primaryText, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        splash.addView(label("SMART SHIFT SCHEDULE & ALARM", 10f, secondaryText, true).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        setContentView(splash)
    }

    private fun tr(indonesian: String, english: String): String =
        if (language == "en") english else indonesian

    private fun currentLocale(): Locale =
        if (language == "en") Locale.ENGLISH else Locale("id", "ID")

    private fun toggleAppearanceMode() {
        darkMode = !darkMode
        val palette = wallpaperIndex % 5
        wallpaperIndex = if (darkMode) palette else palette + 5
        saveAppearance()
        buildDashboard()
    }

    private fun buildDashboard() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(backgroundColor) }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(10)); setBackgroundColor(backgroundColor)
        }
        val brandBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        brandBlock.addView(label("SHIFT ALARM", 20f, primaryText, true))
        brandBlock.addView(label("SMART SHIFT SCHEDULE & ALARM", 10f, secondaryText, true))
        topBar.addView(brandBlock, LinearLayout.LayoutParams(0, dp(52), 1f))
        topBar.addView(actionButton(if (darkMode) "☼" else "☾", accent) { toggleAppearanceMode() }, LinearLayout.LayoutParams(dp(48), dp(42)))
        root.addView(topBar, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.TRANSPARENT); isFillViewport = true; clipToPadding = false }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(20)) }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        bottomNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8)); setBackgroundColor(cardColor)
        }
        root.addView(bottomNavigation, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        renderDashboard()
    }

    private data class ScheduleEntry(val date: LocalDate, val code: String, val pattern: ShiftPattern)

    private fun refreshPatternContext(date: LocalDate) {
        val dateMonth = YearMonth.from(date)
        activePattern = if (editingPatternMonth == dateMonth) {
            editingPattern ?: patternAssignments.getPattern(date)
        } else {
            patternAssignments.getPattern(date)
        }
        store = ShiftScheduleStore(this, activePattern)
        scheduler = AlarmScheduler(this, activePattern)
        alarmPreferences = AlarmPreferences(this, activePattern)
    }

    private fun invalidateScheduleCache() {
        cachedActiveEntries = null
    }

    private fun activeScheduleEntries(): List<ScheduleEntry> {
        cachedActiveEntries?.let { return it }
        return ShiftPattern.values().flatMap { pattern ->
            ShiftScheduleStore(this, pattern).getAllShifts().mapNotNull { (date, code) ->
                if (patternAssignments.getPattern(date) == pattern) ScheduleEntry(date, code, pattern) else null
            }
        }.sortedWith(compareBy<ScheduleEntry>({ it.date }, { it.pattern.id }))
            .also { cachedActiveEntries = it }
    }

    private fun rescheduleFutureShifts() {
        val today = LocalDate.now()
        for (pattern in ShiftPattern.values()) {
            val patternStore = ShiftScheduleStore(this, pattern)
            val patternScheduler = AlarmScheduler(this, pattern)
            for ((date, code) in patternStore.getAllShifts()) {
                val assignedPattern = patternAssignments.getPattern(date)
                if (assignedPattern != pattern) {
                    // The old pattern remains stored, but must no longer ring on this date.
                    patternScheduler.cancelShift(date, code)
                    continue
                }
                // Keep a pending snooze for an active schedule during routine rescheduling.
                patternScheduler.cancelScheduledAlarms(date, code)
                if (!date.isBefore(today.minusDays(1)) && patternScheduler.canScheduleExactAlarms()) {
                    runCatching { patternScheduler.scheduleShift(date, code) }
                }
            }
        }
    }

    private fun renderDashboard(animateTransition: Boolean = false) {
        content.animate().cancel()
        content.alpha = 1f
        content.translationY = 0f
        content.translationX = 0f
        content.removeAllViews()
        content.background = android.graphics.drawable.ColorDrawable(backgroundColor)
        refreshPatternContext(selectedDate)
        if (currentTab == "summary") {
            renderSummaryScreen()
            addBottomNavigation()
            if (animateTransition) animateContentIn()
            return
        }
        if (currentTab == "profile") {
            renderProfileScreen()
            addBottomNavigation()
            if (animateTransition) animateContentIn()
            return
        }



        val hero = card()
        hero.addView(label(tr("DASHBOARD", "DASHBOARD"), 11f, accent, true))
        addSpaceTo(hero, 8)
        hero.addView(label(tr("Atur jadwal, biarkan alarm mengingatkan.", "Set your schedule and let the alarm remind you."), 17f, primaryText, true))
        addSpaceTo(hero, 7)
        hero.addView(label(tr("Jadwal tersimpan otomatis mengaktifkan alarm mulai, alarm selesai, dan pengingat absen 30 menit sebelumnya.", "Saved schedules automatically activate start, end, and 30-minute attendance reminders."), 12f, secondaryText, false))
        content.addView(hero)
        addSpace(16)

        val nextCard = card()
        nextCard.addView(label(tr("DINAS BERIKUTNYA", "UPCOMING SHIFT"), 11f, accent, true))
        addSpaceTo(nextCard, 8)
        upcomingText = label("", 14.5f, primaryText, true)
        nextCard.addView(upcomingText)
        addSpaceTo(nextCard, 5)
        nextCard.addView(label(tr("Pengingat persiapan otomatis 30 menit sebelum alarm utama.", "Automatic preparation reminder 30 minutes before the main alarm."), 12f, secondaryText, false))
        content.addView(nextCard)
        updateUpcoming()
        addSpace(18)

        val calendarCard = card()
        val calendarHeader = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        calendarHeader.addView(label(tr("KALENDER DINAS", "SHIFT CALENDAR"), 13f, primaryText, true), LinearLayout.LayoutParams(0, -2, 1f))
        calendarHeader.addView(actionButton("‹", accent) {
            displayedMonth = displayedMonth.minusMonths(1)
            patternMonth = displayedMonth
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        calendarHeader.addView(spaceView(6))
        calendarHeader.addView(actionButton("›", accent) {
            displayedMonth = displayedMonth.plusMonths(1)
            patternMonth = displayedMonth
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        calendarCard.addView(calendarHeader)
        addSpaceTo(calendarCard, 12)
        monthLabel = label("", 17f, primaryText, true)
        calendarCard.addView(monthLabel)
        addSpaceTo(calendarCard, 10)
        calendarGrid = GridLayout(this).apply { columnCount = 7; alignmentMode = GridLayout.ALIGN_BOUNDS }
        calendarCard.addView(calendarGrid)
        addSpaceTo(calendarCard, 10)
        calendarCard.addView(label(tr("Warna menandai jenis shift. Ketuk tanggal untuk memilih atau mengubah jadwal.", "Colors indicate shift types. Tap a date to select or edit its schedule."), 11f, secondaryText, false))
        content.addView(calendarCard)
        renderCalendar()
        addSpace(18)

        val editor = card()
        editor.addView(label(tr("ATUR JADWAL DINAS", "SET SHIFT SCHEDULE"), 13f, primaryText, true))
        addSpaceTo(editor, 12)
        selectedDateLabel = label(selectedDate.format(DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", currentLocale())), 16f, accent, true)
        editor.addView(selectedDateLabel)
        addSpaceTo(editor, 10)
        editor.addView(label(tr("Pilih kode shift", "Choose shift code"), 12f, secondaryText, true))
        addSpaceTo(editor, 6)
        shiftSpinner = Spinner(this)
        val options = ShiftDefinitions.all(activePattern).map { "${it.code}   •   ${it.startTime} – ${it.endTime}" }
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, options) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = super.getView(position, convertView, parent) as TextView
                item.setTextColor(primaryText)
                item.textSize = 13f
                item.setPadding(dp(12), dp(8), dp(12), dp(8))
                return item
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val item = super.getDropDownView(position, convertView, parent) as TextView
                item.setTextColor(primaryText)
                item.setTextSize(14f)
                item.setPadding(dp(14), dp(12), dp(14), dp(12))
                item.setBackgroundColor(cardColor)
                return item
            }
        }
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        shiftSpinner.adapter = adapter
        val existing = store.getShift(selectedDate)
        val selectedIndex = ShiftDefinitions.all(activePattern).indexOfFirst { it.code == existing }
        if (selectedIndex >= 0) shiftSpinner.setSelection(selectedIndex)
        editor.addView(shiftSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpaceTo(editor, 8)
        editor.addView(label(tr("Pengaturan jam khusus tanggal ini", "Custom times for this date"), 11f, secondaryText, true))
        addSpaceTo(editor, 6)
        val alarmTimeActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        alarmTimeActions.addView(actionButton(tr("ATUR JAM MULAI", "SET START TIME"), accent) { openAlarmTimePicker(AlarmScheduler.ALARM_TYPE_START) },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        alarmTimeActions.addView(View(this), LinearLayout.LayoutParams(dp(8), 1))
        alarmTimeActions.addView(actionButton(tr("ATUR JAM SELESAI", "SET END TIME"), Color.rgb(61, 91, 125)) { openAlarmTimePicker(AlarmScheduler.ALARM_TYPE_END) },
            LinearLayout.LayoutParams(0, dp(44), 1f))
        editor.addView(alarmTimeActions)
        addSpaceTo(editor, 12)
        editor.addView(actionButton(tr("SIMPAN JADWAL", "SAVE SCHEDULE"), accent) { saveSchedule() })
        addSpaceTo(editor, 8)
        editor.addView(actionButton(tr("HAPUS JADWAL TANGGAL INI", "DELETE THIS DATE"), Color.rgb(190, 75, 87)) { removeSchedule() })
        addSpaceTo(editor, 12)
        content.addView(editor)
        addBottomNavigation()
        if (animateTransition) animateContentIn()
    }

    private fun renderSummaryScreen() {
        val header = card()
        header.addView(label(tr("RINGKASAN JADWAL", "SCHEDULE SUMMARY"), 12f, accent, true))
        addSpaceTo(header, 8)
        header.addView(label(tr("Rekap seluruh jadwal dinas dalam satu bulan.", "Monthly summary of all scheduled shifts."), 13f, primaryText, true))
        content.addView(header)
        addSpace(12)

        val monthCard = card()
        val monthRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        monthRow.addView(actionButton("‹", accent) {
            summaryMonth = summaryMonth.minusMonths(1)
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        monthRow.addView(label(summaryMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale())), 15f, primaryText, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -2, 1f))
        monthRow.addView(actionButton("›", accent) {
            summaryMonth = summaryMonth.plusMonths(1)
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        monthCard.addView(monthRow)
        content.addView(monthCard)
        addSpace(12)

        val schedules = activeScheduleEntries().filter { YearMonth.from(it.date) == summaryMonth }
        val summaryCard = card()
        summaryCard.addView(label(tr("TOTAL JADWAL BULAN INI", "MONTHLY TOTAL"), 11f, accent, true))
        addSpaceTo(summaryCard, 6)
        summaryCard.addView(label(schedules.size.toString() + if (language == "en") " scheduled days" else " hari terjadwal", 15f, primaryText, true))
        addSpaceTo(summaryCard, 12)
        if (schedules.isEmpty()) {
            summaryCard.addView(label(tr("Belum ada jadwal pada bulan ini.", "No schedules for this month."), 13f, secondaryText, false))
        } else {
            summaryCard.addView(label(tr("REKAP KODE SHIFT", "SHIFT CODE TOTALS"), 10f, secondaryText, true))
            addSpaceTo(summaryCard, 5)
            schedules.groupingBy { it.code }.eachCount().toSortedMap().forEach { (code, count) ->
                summaryCard.addView(label("$code   •   $count " + if (language == "en") "days" else "hari", 12f, primaryText, false))
            }
            addSpaceTo(summaryCard, 12)
            summaryCard.addView(label(tr("DAFTAR JADWAL BULAN INI", "THIS MONTH'S SCHEDULES"), 10f, secondaryText, true))
            schedules.forEach { entry ->
                val shift = ShiftDefinitions.find(entry.code, entry.pattern)
                val prefs = AlarmPreferences(this, entry.pattern)
                val startShown = shift?.let { prefs.getStartAlarmTime(entry.date, it.startTime) }?.toString() ?: "--:--"
                val endShown = shift?.let { prefs.getEndAlarmTime(entry.date, it.endTime) }?.toString() ?: "--:--"
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(9), 0, dp(9))
                }
                row.addView(label(entry.date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", currentLocale())), 12f, primaryText, true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                val detail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
                detail.addView(label(entry.code, 11f, accent, true))
                detail.addView(label("$startShown–$endShown", 10f, secondaryText, false))
                row.addView(detail)
                row.setOnClickListener {
                    selectedDate = entry.date
                    editingPattern = null
                    editingPatternMonth = null
                    refreshPatternContext(entry.date)
                    displayedMonth = YearMonth.from(entry.date)
                    patternMonth = displayedMonth
                    currentTab = "home"
                    renderDashboard()
                }
                summaryCard.addView(row)
                val line = View(this).apply { setBackgroundColor(if (darkMode) Color.rgb(43, 57, 76) else Color.rgb(229, 234, 241)) }
                summaryCard.addView(line, LinearLayout.LayoutParams(-1, dp(1)))
            }
        }
        content.addView(summaryCard)
    }

    private fun renderProfileScreen() {
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label(tr("PENGATURAN", "SETTINGS"), 17f, primaryText, true))
        heading.addView(label(tr("Atur tampilan, bahasa, alarm dan notifikasi.", "Customize appearance, language, alarms and notifications."), 10f, secondaryText, false))
        content.addView(heading)
        addSpace(9)

        // 1) Appearance: compact controls, built-in wallpapers only.
        val appearance = card().apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
        appearance.addView(label(tr("TAMPILAN", "APPEARANCE"), 11f, accent, true))
        addSpaceTo(appearance, 5)
        val appearanceGrid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        addProfileTile(appearanceGrid, if (darkMode) "◐" else "◑",
            if (darkMode) tr("MODE TERANG", "LIGHT MODE") else tr("MODE GELAP", "DARK MODE"), accent) { toggleAppearanceMode() }
        addProfileTile(appearanceGrid, "◈", tr("WARNA TEMA", "THEME COLOR"), accent) { openThemeSettings() }
        addProfileTile(appearanceGrid, "▧", tr("WALLPAPER", "WALLPAPER"), secondaryText, 9.5f) { openWallpaperSettings() }
        appearance.addView(appearanceGrid)
        content.addView(appearance)
        addSpace(8)

        // 2) Language: one compact row.
        val languageCard = card().apply { setPadding(dp(12), dp(9), dp(12), dp(9)) }
        languageCard.addView(label(tr("BAHASA", "LANGUAGE"), 11f, accent, true))
        addSpaceTo(languageCard, 3)
        val languageRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        languageRow.addView(label(tr("Bahasa aplikasi", "App language"), 11f, primaryText, false),
            LinearLayout.LayoutParams(0, -2, 1f))
        val languageSpinner = Spinner(this)
        val languageOptions = arrayOf("Indonesia", "English")
        languageSpinner.adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, languageOptions
        ) {
            private fun styled(position: Int, dropdown: Boolean): TextView =
                TextView(this@MainActivity).apply {
                    text = languageOptions[position]
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(primaryText)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(9), dp(7), dp(9), dp(7))
                    minHeight = dp(38)
                    setCompoundDrawablesRelative(flatFlagDrawable(if (position == 0) "ID" else "EN"), null, null, null)
                    compoundDrawablePadding = dp(7)
                    if (dropdown) {
                        background = rounded(
                            if (position == languageSpinner.selectedItemPosition) {
                                if (darkMode) Color.rgb(39, 61, 84) else Color.rgb(226, 238, 249)
                            } else cardColor, 9
                        )
                    }
                }
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                styled(position, false)
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                styled(position, true)
        }
        languageSpinner.setSelection(if (language == "en") 1 else 0)
        languageSpinner.backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
        languageSpinner.setPopupBackgroundDrawable(rounded(cardColor, 12))
        languageSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val next = if (position == 1) "en" else "id"
                if (next != language) {
                    language = next
                    saveAppearance()
                    renderDashboard()
                }
            }
        }
        languageRow.addView(languageSpinner, LinearLayout.LayoutParams(dp(164), dp(38)))
        languageCard.addView(languageRow)
        content.addView(languageCard)
        addSpace(8)

        // 3) Alarm and notifications: existing detailed settings remain available.
        val alarmCard = card().apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
        alarmCard.addView(label(tr("ALARM DAN NOTIFIKASI", "ALARMS & NOTIFICATIONS"), 11f, accent, true))
        addSpaceTo(alarmCard, 5)
        val alarmGrid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        addProfileTile(alarmGrid, "♫", tr("SUARA ALARM", "ALARM SOUND"), accent) { openSoundSettings() }
        addProfileTile(alarmGrid, "♬", tr("PENGINGAT ABSEN", "ATTENDANCE REMINDER"), Color.rgb(61, 132, 145)) { openAttendanceReminderSettings() }
        val exactAllowed = scheduler.canScheduleExactAlarms()
        val notificationsAllowed = notificationPermissionReady()
        val fullScreenAllowed = fullScreenAlarmReady()
        val permissionColor = if (exactAllowed && fullScreenAllowed && notificationsAllowed) Color.rgb(43, 145, 119) else Color.rgb(196, 67, 78)
        addProfileTile(alarmGrid, "◷", tr("IZIN ALARM", "ALARM PERMISSIONS"), permissionColor) { openAlarmPermissions() }
        alarmCard.addView(alarmGrid)
        content.addView(alarmCard)
        addSpace(8)

        val patternCard = card().apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
        patternCard.addView(label(tr("POLA JADWAL DINAS", "SHIFT SCHEDULE PATTERN"), 11f, accent, true))
        addSpaceTo(patternCard, 7)
        val patternMonthRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        patternMonthRow.addView(actionButton("‹", accent) {
            patternMonth = patternMonth.minusMonths(1)
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        patternMonthRow.addView(
            label(patternMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale())), 13f, primaryText, true)
                .apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        patternMonthRow.addView(actionButton("›", accent) {
            patternMonth = patternMonth.plusMonths(1)
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        patternCard.addView(patternMonthRow)
        addSpaceTo(patternCard, 8)
        patternCard.addView(label(tr("Pola utama berlaku untuk seluruh tanggal: bulan lalu, berjalan, dan mendatang.", "The main pattern applies to all dates: past, current, and future months."), 11f, secondaryText, false))
        addSpaceTo(patternCard, 6)
        val globalPatternSpinner = createPatternSpinner(patternAssignments.getMonthDefault(patternMonth))
        patternCard.addView(globalPatternSpinner, LinearLayout.LayoutParams(-1, dp(44)))
        addSpaceTo(patternCard, 8)
        patternCard.addView(actionButton(tr("TERAPKAN KE SEMUA TANGGAL", "APPLY TO ALL DATES"), accent) {
            val chosenPattern = ShiftPattern.values()[globalPatternSpinner.selectedItemPosition]
            patternAssignments.setGlobalPattern(chosenPattern)
            editingPattern = null
            editingPatternMonth = null
            invalidateScheduleCache()
            refreshPatternContext(selectedDate)
            if (scheduler.canScheduleExactAlarms()) rescheduleFutureShifts()
            Toast.makeText(this, tr(
                "${chosenPattern.title} diterapkan ke seluruh tanggal. Data jadwal dan jam shift tetap tersimpan. Anda dapat mengatur campuran pola lagi melalui kalender.",
                "${chosenPattern.title} applied to every date. Saved shifts and times are preserved. You can assign mixed patterns again in the calendar."
            ), Toast.LENGTH_LONG).show()
            renderDashboard()
        })
        addSpaceTo(patternCard, 7)
        patternCard.addView(label(tr("Setelah pola utama diterapkan, Anda tetap dapat memilih tanggal tertentu dan menyimpan shift dari pola lain. Tanggal lain tidak berubah.", "After applying the main pattern, you can still select individual dates and save a shift from the other pattern. Other dates remain unchanged."), 10f, secondaryText, false))
        addSpaceTo(patternCard, 12)
        patternCard.addView(label(tr("PENGATURAN POLA PER BULAN", "MONTH-SPECIFIC PATTERN"), 10f, accent, true))
        addSpaceTo(patternCard, 6)
        val monthPatternSpinner = createPatternSpinner(
            editingPattern?.takeIf { editingPatternMonth == patternMonth }
                ?: patternAssignments.getMonthDefault(patternMonth)
        )
        patternCard.addView(monthPatternSpinner, LinearLayout.LayoutParams(-1, dp(42)))
        addSpaceTo(patternCard, 7)
        patternCard.addView(actionButton(tr("ATUR BULAN INI", "SET THIS MONTH"), Color.rgb(61, 132, 145)) {
            val chosenPattern = ShiftPattern.values()[monthPatternSpinner.selectedItemPosition]
            patternAssignments.setMonthDefault(patternMonth, chosenPattern)
            editingPattern = chosenPattern
            editingPatternMonth = patternMonth
            invalidateScheduleCache()
            refreshPatternContext(selectedDate)
            if (scheduler.canScheduleExactAlarms()) rescheduleFutureShifts()
            Toast.makeText(this, tr(
                "${chosenPattern.title} menjadi pola dasar bulan ${patternMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale()))}. Pola tanggal lain tetap dapat diatur terpisah.",
                "${chosenPattern.title} is now the default for ${patternMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale()))}. Individual dates can still use another pattern."
            ), Toast.LENGTH_LONG).show()
            renderDashboard()
        })
        addSpaceTo(patternCard, 7)
        patternCard.addView(label(tr("Atur pola per bulan untuk membuat kombinasi antarbulan. Untuk mencampur pola dalam satu bulan, pilih tanggal dan simpan shift dengan pola yang diinginkan.", "Set a pattern per month to mix patterns across months. To mix patterns within one month, select dates and save shifts using the desired pattern."), 10f, secondaryText, false))
        content.addView(patternCard)

        val version = label("VERSI APK  •  Shift Alarm v${BuildConfig.VERSION_NAME}", 9f, secondaryText, true).apply { gravity = Gravity.CENTER }
        content.addView(version, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        content.addView(label("© 2026 mahendradba", 9f, secondaryText, false).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
    }

    private fun addProfileTile(grid: GridLayout, symbol: String, title: String, tileColor: Int, titleSize: Float = 9.5f, action: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(6), dp(7), dp(6)); background = rounded(cardColor, 12)
            isClickable = true; isFocusable = true
            setOnClickListener { action() }
        }
        tile.addView(label(symbol, 22f, tileColor, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(27), dp(32)))
        tile.addView(label(title, titleSize, primaryText, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 2
            isSingleLine = false
            ellipsize = TextUtils.TruncateAt.END
        },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        grid.addView(tile, GridLayout.LayoutParams().apply {
            width = 0; height = dp(56); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(2), dp(2), dp(2), dp(2))
        })
    }

    private fun addBottomNavigation() {
        bottomNavigation.removeAllViews()
        val tabs = listOf(
            Triple("home", tr("HOME", "HOME"), "⌂"),
            Triple("summary", tr("RINGKASAN", "SUMMARY"), "▤"),
            Triple("profile", tr("PROFIL", "PROFILE"), "⚙")
        )
        tabs.forEach { (key, title, glyph) ->
            val selected = currentTab == key
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(4), dp(5), dp(3))
                background = rippleBackground(
                    if (selected) accent else Color.TRANSPARENT, 14
                )
                isClickable = true
                isFocusable = true
                setOnClickListener { clickedView ->
                    if (currentTab != key) {
                        // A restrained press-and-release scale: visible feedback without a sharp bounce.
                        clickedView.animate().cancel()
                        clickedView.animate()
                            .scaleX(0.97f)
                            .scaleY(0.97f)
                            .setDuration(65)
                            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                            .withEndAction {
                                clickedView.animate()
                                    .scaleX(1f)
                                    .scaleY(1f)
                                    .setDuration(100)
                                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                                    .withEndAction {
                                        currentTab = key
                                        renderDashboard(animateTransition = true)
                                    }
                                    .start()
                            }
                            .start()
                    }
                }
            }
            item.addView(TextView(this).apply {
                text = glyph
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.WHITE else secondaryText)
                typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(-1, dp(21)))
            item.addView(TextView(this).apply {
                text = title
                textSize = 9.5f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (selected) Color.WHITE else secondaryText)
                setPadding(0, dp(1), 0, 0)
            }, LinearLayout.LayoutParams(-1, dp(16)))
            val indicator = View(this).apply {
                background = rounded(if (selected) Color.WHITE else Color.TRANSPARENT, 4)
                alpha = if (selected) 1f else 0f
            }
            item.addView(indicator, LinearLayout.LayoutParams(dp(if (selected) 24 else 8), dp(3)).apply {
                topMargin = dp(2)
            })
            bottomNavigation.addView(
                item,
                LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
            )
        }
    }

    private fun renderCalendar() {
        monthLabel.text = displayedMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale()))
        if (::selectedDateLabel.isInitialized) {
            selectedDateLabel.text = selectedDate.format(DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", currentLocale()))
        }
        calendarGrid.removeAllViews()
        val weekdays = if (language == "en") listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN") else listOf("SEN", "SEL", "RAB", "KAM", "JUM", "SAB", "MIN")
        weekdays.forEach { day ->
            val tv = label(day, 9f, secondaryText, true).apply { gravity = Gravity.CENTER }
            calendarGrid.addView(tv, GridLayout.LayoutParams().apply {
                width = 0; height = dp(32); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }
        val firstDayOffset = displayedMonth.atDay(1).dayOfWeek.value - 1
        repeat(firstDayOffset) {
            calendarGrid.addView(View(this), GridLayout.LayoutParams().apply {
                width = 0; height = dp(44); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }
        for (day in 1..displayedMonth.lengthOfMonth()) {
            val date = displayedMonth.atDay(day)
            val datePattern = patternAssignments.getPattern(date)
            val code = ShiftScheduleStore(this, datePattern).getShift(date)
            val isSelected = date == selectedDate
            val isToday = date == LocalDate.now()
            val cell = TextView(this).apply {
                text = if (code == null) "$day" else "$day\n$code"
                textSize = if (code == null) 10f else 9f
                setTextColor(if (isSelected) Color.WHITE else if (code != null) Color.WHITE else primaryText)
                gravity = Gravity.CENTER
                typeface = if (isSelected || isToday || code != null) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = rounded(if (isSelected) accent else shiftColor(code), 10)
                setPadding(1, dp(2), 1, dp(2))
                var touchX = 0f
                var touchY = 0f
                setOnTouchListener { view, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            touchX = event.x
                            touchY = event.y
                            true
                        }
                        MotionEvent.ACTION_UP -> {
                            val dx = event.x - touchX
                            val dy = event.y - touchY
                            if (abs(dx) > dp(55) && abs(dy) < dp(45)) {
                                displayedMonth = if (dx < 0) displayedMonth.plusMonths(1) else displayedMonth.minusMonths(1)
                                patternMonth = displayedMonth
                                renderDashboard()
                            } else {
                                view.performClick()
                            }
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> true
                        else -> true
                    }
                }
                setOnClickListener {
                    selectedDate = date
                    patternMonth = YearMonth.from(date)
                    renderDashboard()
                }
            }
            calendarGrid.addView(cell, GridLayout.LayoutParams().apply {
                width = 0; height = dp(50)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
    }

    private fun shiftColor(code: String?): Int {
        return when (code) {
            "SF", "SO" -> Color.rgb(48, 132, 190)
            "PF", "PO" -> Color.rgb(37, 153, 121)
            "MF", "MO", "MF1", "MO1", "MF2", "MO2" -> Color.rgb(132, 94, 190)
            "PSF", "PSO" -> Color.rgb(48, 132, 190)
            "R" -> Color.rgb(190, 137, 55)
            else -> if (darkMode) Color.rgb(31, 46, 67) else Color.rgb(226, 233, 241)
        }
    }

    private fun updateUpcoming() {
        val upcoming = activeScheduleEntries().filter { !it.date.isBefore(LocalDate.now()) }.minByOrNull { it.date }
        upcomingText.text = if (upcoming == null) {
            tr("Belum ada jadwal tersimpan", "No saved schedule yet")
        } else {
            val shift = ShiftDefinitions.find(upcoming.code, upcoming.pattern)
            val prefs = AlarmPreferences(this, upcoming.pattern)
            val startTime = shift?.let { prefs.getStartAlarmTime(upcoming.date, it.startTime) }?.toString() ?: "--:--"
            "${upcoming.code}  •  ${upcoming.date.format(DateTimeFormatter.ofPattern("dd MMMM yyyy", currentLocale()))}\n${tr("Mulai", "Starts")} $startTime"
        }
    }

    private fun updateScheduleSummary() {
        val schedules = activeScheduleEntries()
        scheduleSummary.text = if (schedules.isEmpty()) {
            tr("Belum ada jadwal. Pilih tanggal pada kalender lalu simpan shift.", "No schedule yet. Select a calendar date and save a shift.")
        } else {
            schedules.joinToString("\n") { entry ->
                val shift = ShiftDefinitions.find(entry.code, entry.pattern)
                "${entry.date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", currentLocale()))}   •   ${entry.pattern.title}   •   ${entry.code}   •   ${shift?.startTime ?: ""}"
            }
        }
    }

    private fun saveSchedule() {
        refreshPatternContext(selectedDate)
        val shift = ShiftDefinitions.all(activePattern).getOrNull(shiftSpinner.selectedItemPosition) ?: return
        val previousPattern = patternAssignments.getPattern(selectedDate)
        val previousStore = ShiftScheduleStore(this, previousPattern)
        val previousScheduler = AlarmScheduler(this, previousPattern)
        val oldCode = previousStore.getShift(selectedDate)
        try {
            if (oldCode != null) previousScheduler.cancelShift(selectedDate, oldCode)
            patternAssignments.setDate(selectedDate, activePattern)
            store.setShift(selectedDate, shift.code)
            invalidateScheduleCache()
            if (scheduler.canScheduleExactAlarms()) {
                if (!selectedDate.isBefore(LocalDate.now().minusDays(1))) {
                    scheduler.scheduleShift(selectedDate, shift.code)
                }
                Toast.makeText(this, tr("Jadwal ${shift.code} • ${activePattern.title} tersimpan dan alarm dijadwalkan.", "Schedule ${shift.code} • ${activePattern.title} saved and alarms scheduled."), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, tr("Jadwal tersimpan. Aktifkan izin alarm tepat.", "Schedule saved. Enable exact alarm permission."), Toast.LENGTH_LONG).show()
            }
            renderDashboard()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                tr("Jadwal tersimpan, tetapi penjadwalan alarm gagal: ${e.message}", "Schedule saved, but alarm scheduling failed: ${e.message}"),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun removeSchedule() {
        val assignedPattern = patternAssignments.getPattern(selectedDate)
        val assignedStore = ShiftScheduleStore(this, assignedPattern)
        val assignedScheduler = AlarmScheduler(this, assignedPattern)
        val assignedPreferences = AlarmPreferences(this, assignedPattern)
        val oldCode = assignedStore.getShift(selectedDate)
        if (oldCode == null) {
            Toast.makeText(this, tr("Tidak ada jadwal pada tanggal ini.", "No schedule on this date."), Toast.LENGTH_SHORT).show()
            return
        }
        assignedScheduler.cancelShift(selectedDate, oldCode)
        assignedStore.removeShift(selectedDate)
        invalidateScheduleCache()
        assignedPreferences.clearAlarmTime(selectedDate)
        Toast.makeText(this, tr("Jadwal berhasil dihapus.", "Schedule deleted."), Toast.LENGTH_SHORT).show()
        renderDashboard()
    }

    private fun notificationPermissionReady(): Boolean {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = manager.getNotificationChannel(AlarmService.CHANNEL_ID)
            if (channel != null && channel.importance < android.app.NotificationManager.IMPORTANCE_HIGH) return false
        }
        return true
    }

    private fun fullScreenAlarmReady(): Boolean =
        canUseFullScreenAlarm() && notificationPermissionReady()

    private fun openAlarmTimePicker(alarmType: String) {
        refreshPatternContext(selectedDate)
        val code = ShiftDefinitions.all(activePattern).getOrNull(shiftSpinner.selectedItemPosition)?.code
            ?: store.getShift(selectedDate)
            ?: return
        val shift = ShiftDefinitions.find(code, activePattern) ?: return
        val isStart = alarmType == AlarmScheduler.ALARM_TYPE_START
        val defaultTime = if (isStart) shift.startTime else shift.endTime
        val current = if (isStart) {
            alarmPreferences.getStartAlarmTime(selectedDate, defaultTime)
        } else {
            alarmPreferences.getEndAlarmTime(selectedDate, defaultTime)
        }
        val title = if (isStart) tr("Atur Jam Mulai", "Set Start Time") else tr("Atur Jam Selesai", "Set End Time")
        TimePickerDialog(this, { _, hour, minute ->
            val selectedTime = java.time.LocalTime.of(hour, minute)
            if (isStart) alarmPreferences.setStartAlarmTime(selectedDate, selectedTime)
            else alarmPreferences.setEndAlarmTime(selectedDate, selectedTime)

            val savedCode = store.getShift(selectedDate)
            if (savedCode != null && scheduler.canScheduleExactAlarms()) {
                runCatching {
                    scheduler.cancelShift(selectedDate, savedCode)
                    scheduler.scheduleShift(selectedDate, savedCode)
                }.onFailure {
                    Toast.makeText(this, "Jam tersimpan, tetapi alarm perlu dijadwalkan ulang: ${it.message}", Toast.LENGTH_LONG).show()
                }
            }
            Toast.makeText(this, "$title tanggal ini: ${selectedTime}", Toast.LENGTH_SHORT).show()
            renderDashboard()
        }, current.hour, current.minute, true).apply { setTitle(title) }.show()
    }

    private fun openThemeSettings() {
        val names = arrayOf(
            "Ocean Cyan", "Royal Blue", "Emerald", "Violet", "Coral",
            "Amber", "Rose", "Sage", "Sky", "Sand",
            "Teal", "Crimson", "Slate", "Mint"
        )
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        lateinit var dialog: android.app.AlertDialog
        fun renderChoices() {
            rows.removeAllViews()
            accents.indices.forEach { index ->
                val choice = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(9), dp(10), dp(9))
                    background = rounded(if (index == accentIndex) {
                        if (darkMode) Color.rgb(42, 62, 84) else Color.rgb(231, 240, 248)
                    } else cardColor, 12)
                    val swatch = View(this@MainActivity).apply {
                        background = rounded(accents[index], 24)
                        elevation = dp(2).toFloat()
                    }
                    addView(swatch, LinearLayout.LayoutParams(dp(30), dp(30)))
                    addView(label(names[index], 13f, if (darkMode) Color.WHITE else primaryText, index == accentIndex),
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
                    if (index == accentIndex) {
                        addView(label("✓  AKTIF", 10f, if (darkMode) Color.WHITE else accents[index], true))
                    }
                    setOnClickListener {
                        accentIndex = index
                        saveAppearance()
                        buildDashboard()
                        renderChoices()
                    }
                }
                rows.addView(choice)
            }
        }
        renderChoices()
        dialog = android.app.AlertDialog.Builder(this)
            .setCustomTitle(label("Warna Tema", 18f, if (darkMode) Color.WHITE else primaryText, true).apply {
                setPadding(dp(20), dp(14), dp(20), dp(8))
            })
            .setView(ScrollView(this).apply {
                setBackgroundColor(cardColor)
                addView(rows)
            })
            .setNegativeButton("Tutup", null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(rounded(cardColor, 18))
    }

    private fun openWallpaperSettings() {
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Pilih Wallpaper Bawaan", "Choose Built-in Wallpaper"))
            .setSingleChoiceItems(wallpaperNames.toTypedArray(), wallpaperIndex) { dialog, selected ->
                wallpaperIndex = selected
                darkMode = selected < 5
                saveAppearance()
                dialog.dismiss()
                renderDashboard()
            }
            .setNegativeButton(tr("Tutup", "Close"), null)
            .show()
    }

    private fun openSoundSettings() {
        val gradual = alarmPreferences.isGradualVolume()
        val duration = alarmPreferences.getRampDurationSeconds()
        val modeLabel = if (gradual) "Bertahap Mengeras" else "Langsung Kencang"
        val options = arrayOf(
            "Pilih nada alarm",
            "Mode suara: $modeLabel",
            "Durasi bertahap: $duration detik"
        )
        android.app.AlertDialog.Builder(this)
            .setTitle("Pengaturan Suara Alarm")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Pilih Nada Alarm")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(
                                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                alarmPreferences.getRingtoneUri() ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            )
                        }
                        @Suppress("DEPRECATION")
                        startActivityForResult(picker, 2401)
                    }
                    1 -> {
                        val choices = arrayOf("Langsung Kencang", "Bertahap Mengeras")
                        val selected = if (alarmPreferences.isGradualVolume()) 1 else 0
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Pilih Mode Volume")
                            .setSingleChoiceItems(choices, selected) { dialog, index ->
                                val useGradual = index == 1
                                alarmPreferences.setGradualVolume(useGradual)
                                dialog.dismiss()
                                Toast.makeText(
                                    this,
                                    if (useGradual) "Mode Bertahap Mengeras aktif" else "Mode Langsung Kencang aktif",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .setNegativeButton("Batal", null)
                            .show()
                    }
                    2 -> {
                        val labels = arrayOf("10 detik", "20 detik", "30 detik", "45 detik", "60 detik", "90 detik", "120 detik")
                        val values = intArrayOf(10, 20, 30, 45, 60, 90, 120)
                        val selected = values.indexOf(alarmPreferences.getRampDurationSeconds()).coerceAtLeast(0)
                        android.app.AlertDialog.Builder(this)
                            .setTitle("Durasi hingga volume maksimal")
                            .setSingleChoiceItems(labels, selected) { dialog, index ->
                                alarmPreferences.setRampDurationSeconds(values[index])
                                dialog.dismiss()
                                Toast.makeText(this, "Durasi ${values[index]} detik disimpan", Toast.LENGTH_SHORT).show()
                            }
                            .setNegativeButton("Batal", null)
                            .show()
                    }
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun openAttendanceReminderSettings() {
        val enabled = android.widget.CheckBox(this).apply {
            text = "Aktifkan pengingat 30 menit sebelum alarm mulai"
            setTextColor(primaryText)
            isChecked = alarmPreferences.isAttendanceReminderEnabled()
        }
        val messageInput = android.widget.EditText(this).apply {
            setText(alarmPreferences.getAttendanceReminderText())
            setTextColor(primaryText)
            setHintTextColor(secondaryText)
            hint = "Tulis pesan pengingat"
            minLines = 2
            maxLines = 4
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(if (darkMode) Color.rgb(31, 46, 67) else Color.rgb(235, 240, 247), 10)
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(enabled)
            addView(actionButton("PILIH NADA PENGINGAT", Color.rgb(61, 112, 125)) {
                val picker = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Pilih Nada Pengingat Absen")
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, alarmPreferences.getAttendanceRingtoneUri() ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                }
                @Suppress("DEPRECATION")
                startActivityForResult(picker, 2403)
            })
            addView(label("Pesan notifikasi", 12f, secondaryText, true))
            addView(messageInput, LinearLayout.LayoutParams(-1, -2))
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Pengingat Absen")
            .setView(layout)
            .setPositiveButton("Simpan", null)
            .setNeutralButton("Pulihkan Default", null)
            .setNegativeButton("Batal", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                alarmPreferences.setAttendanceReminderEnabled(enabled.isChecked)
                alarmPreferences.setAttendanceReminderText(messageInput.text?.toString().orEmpty())
                if (AlarmScheduler(this, ShiftPattern.ONE).canScheduleExactAlarms()) {
                    rescheduleFutureShifts()
                }
                Toast.makeText(this, "Pengaturan pengingat disimpan", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                messageInput.setText(AlarmPreferences.DEFAULT_REMINDER_TEXT)
            }
        }
        dialog.show()
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == 2401) {
            @Suppress("DEPRECATION")
            val uri = data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) as? Uri
            persistRingtoneReadPermission(uri)
            alarmPreferences.setRingtoneUri(uri)
            Toast.makeText(this, tr("Pilihan nada alarm disimpan", "Alarm tone saved"), Toast.LENGTH_SHORT).show()
        } else if (requestCode == 2403) {
            @Suppress("DEPRECATION")
            val uri = data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) as? Uri
            persistRingtoneReadPermission(uri)
            alarmPreferences.setAttendanceRingtoneUri(uri)
            Toast.makeText(this, tr("Nada pengingat absen disimpan", "Attendance reminder tone saved"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun persistRingtoneReadPermission(uri: Uri?) {
        if (uri == null) return
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    override fun onPause() { super.onPause() }
    private fun openDatePicker() {
        DatePickerDialog(this, { _, year, month, day ->
            selectedDate = LocalDate.of(year, month + 1, day)
            displayedMonth = YearMonth.from(selectedDate)
            renderDashboard()
        }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                Toast.makeText(this, tr("Tidak dapat membuka pengaturan alarm.", "Cannot open alarm settings."), Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, tr("Perangkat ini mendukung alarm tepat.", "Exact alarms are supported on this device."), Toast.LENGTH_SHORT).show()
        }
    }

    private fun canUseFullScreenAlarm(): Boolean {
        return if (Build.VERSION.SDK_INT >= 34) {
            getSystemService(android.app.NotificationManager::class.java).canUseFullScreenIntent()
        } else true
    }

    private fun createPatternSpinner(selected: ShiftPattern): Spinner {
        val spinner = Spinner(this)
        val titles = ShiftPattern.values().map { it.title }
        spinner.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, titles) {
            private fun styled(position: Int, dropdown: Boolean): TextView =
                TextView(this@MainActivity).apply {
                    text = titles[position]
                    textSize = 13f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(primaryText)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    minHeight = dp(42)
                    if (dropdown) background = rounded(cardColor, 9)
                }
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                styled(position, false)
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
                styled(position, true)
        }
        spinner.setSelection(selected.ordinal)
        spinner.backgroundTintList = android.content.res.ColorStateList.valueOf(accent)
        spinner.setPopupBackgroundDrawable(rounded(cardColor, 12))
        return spinner
    }

    private fun openAlarmPermissions() {
        val options = arrayOf(
            tr("Izin alarm tepat", "Exact alarm permission"),
            tr("Izin tampilan alarm layar penuh", "Full-screen alarm permission"),
            tr("Izin notifikasi", "Notification permission")
        )
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Izin Shift Alarm", "Shift Alarm Permissions"))
            .setItems(options) { _, which ->
                try {
                    when (which) {
                        0 -> openExactAlarmSettings()
                        1 -> if (Build.VERSION.SDK_INT >= 34) {
                            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                        } else openExactAlarmSettings()
                        2 -> {
                            val settingsIntent = if (Build.VERSION.SDK_INT >= 26) {
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                            startActivity(settingsIntent)
                        }
                    }
                } catch (_: Exception) {
                    Toast.makeText(this, tr("Tidak dapat membuka pengaturan izin.", "Cannot open permission settings."), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(tr("Tutup", "Close"), null)
            .show()
    }

    private fun saveAppearance() {
        getSharedPreferences("shift_alarm_appearance", MODE_PRIVATE).edit()
            .putBoolean("dark_mode", darkMode)
            .putInt("accent_index", accentIndex)
            .putInt("wallpaper_index", wallpaperIndex)
            .putString("language", language)
            .apply()
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized && ::store.isInitialized && ::scheduler.isInitialized) {
            invalidateScheduleCache()
            renderDashboard()
        }
    }

    private fun flatFlagDrawable(code: String): android.graphics.drawable.Drawable =
        object : android.graphics.drawable.Drawable() {
            private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun draw(canvas: android.graphics.Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (code == "ID") {
                    paint.color = Color.rgb(220, 45, 55)
                    canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.top + h / 2f, paint)
                    paint.color = Color.WHITE
                    canvas.drawRect(b.left.toFloat(), b.top + h / 2f, b.right.toFloat(), b.bottom.toFloat(), paint)
                } else {
                    paint.color = Color.rgb(25, 48, 95)
                    canvas.drawRect(b, paint)
                    paint.color = Color.WHITE
                    paint.strokeWidth = h * 0.27f
                    canvas.drawLine(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
                    canvas.drawLine(b.right.toFloat(), b.top.toFloat(), b.left.toFloat(), b.bottom.toFloat(), paint)
                    paint.strokeWidth = h * 0.43f
                    canvas.drawLine(b.centerX().toFloat(), b.top.toFloat(), b.centerX().toFloat(), b.bottom.toFloat(), paint)
                    canvas.drawLine(b.left.toFloat(), b.centerY().toFloat(), b.right.toFloat(), b.centerY().toFloat(), paint)
                    paint.color = Color.rgb(205, 45, 55)
                    paint.strokeWidth = h * 0.13f
                    canvas.drawLine(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
                    canvas.drawLine(b.right.toFloat(), b.top.toFloat(), b.left.toFloat(), b.bottom.toFloat(), paint)
                    paint.strokeWidth = h * 0.22f
                    canvas.drawLine(b.centerX().toFloat(), b.top.toFloat(), b.centerX().toFloat(), b.bottom.toFloat(), paint)
                    canvas.drawLine(b.left.toFloat(), b.centerY().toFloat(), b.right.toFloat(), b.centerY().toFloat(), paint)
                }
            }
            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }.apply { setBounds(0, 0, dp(24), dp(16)) }

    private fun animateContentIn() {
        // Animate only deliberate tab changes; routine redraws remain visually stationary.
        content.animate().cancel()
        content.translationY = 0f
        content.translationX = 0f
        content.scaleX = 0.985f
        content.scaleY = 0.985f
        content.alpha = 0.90f
        content.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(135)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(cardColor, 18)
        elevation = dp(4).toFloat()
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = textValue
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun actionButton(textValue: String, color: Int, action: () -> Unit): TextView =
        TextView(this).apply {
            text = textValue
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rippleBackground(color, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minHeight = dp(54)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun rippleBackground(color: Int, radius: Int): android.graphics.drawable.Drawable =
        android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.argb(38, 255, 255, 255)),
            rounded(color, radius),
            rounded(Color.WHITE, radius)
        )

    private fun addSpace(height: Int) { content.addView(spaceView(height)) }
    private fun addSpaceTo(parent: LinearLayout, height: Int) { parent.addView(spaceView(height)) }
    private fun spaceView(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
