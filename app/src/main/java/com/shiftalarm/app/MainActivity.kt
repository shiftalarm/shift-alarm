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
import android.widget.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var store: ShiftScheduleStore
    private var activePattern = ShiftPattern.ONE
    private lateinit var scheduler: AlarmScheduler
    private lateinit var alarmPreferences: AlarmPreferences
    private lateinit var content: LinearLayout
    private lateinit var bottomNavigation: LinearLayout
    private lateinit var monthLabel: TextView
    private lateinit var calendarGrid: GridLayout
    private lateinit var selectedDateLabel: TextView
    private lateinit var shiftSpinner: Spinner
    private lateinit var statusText: TextView
    private lateinit var exactAlarmStatusText: TextView
    private lateinit var fullScreenStatusText: TextView
    private lateinit var upcomingText: TextView
    private lateinit var scheduleSummary: TextView

    private var selectedDate = LocalDate.now()
    private var displayedMonth = YearMonth.now()
    private var darkMode = true
    private var accentIndex = 0
    private var wallpaperIndex = 0
    private var currentTab = "home"
    private var language = "id"
    private var summaryPeriod = "ALL"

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
        store = ShiftScheduleStore(this, activePattern)
        scheduler = AlarmScheduler(this, activePattern)
        alarmPreferences = AlarmPreferences(this, activePattern)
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

    private fun changePattern(pattern: ShiftPattern) {
        val previousPattern = activePattern
        if (previousPattern == pattern) return
        activePattern = pattern
        getSharedPreferences("shift_alarm_pattern", MODE_PRIVATE).edit()
            .putString("active_pattern", pattern.id).apply()
        store = ShiftScheduleStore(this, activePattern)
        scheduler = AlarmScheduler(this, activePattern)
        alarmPreferences = AlarmPreferences(this, activePattern)
        if (scheduler.canScheduleExactAlarms()) {
            store.getAllShifts().forEach { (date, code) ->
                runCatching { scheduler.scheduleShift(date, code) }
            }
        }
        renderDashboard()
    }

    private fun renderDashboard() {
        content.animate().cancel()
        content.alpha = 0f
        content.translationY = dp(7).toFloat()
        content.removeAllViews()
        content.background = android.graphics.drawable.ColorDrawable(backgroundColor)
        if (currentTab == "summary") {
            renderSummaryScreen()
            addBottomNavigation()
            animateContentIn()
            return
        }
        if (currentTab == "profile") {
            renderProfileScreen()
            addBottomNavigation()
            animateContentIn()
            return
        }

        val hero = card()
        hero.addView(label(tr("DASHBOARD", "DASHBOARD"), 11f, accent, true))
        addSpaceTo(hero, 8)
        hero.addView(label(tr("Atur jadwal, biarkan alarm mengingatkan.", "Set your schedule and let the alarm remind you."), 17f, primaryText, true))
        addSpaceTo(hero, 7)
        hero.addView(label(tr("Jadwal tersimpan otomatis mengaktifkan alarm mulai, alarm selesai, dan pengingat absen 30 menit sebelumnya.", "Saved schedules automatically activate start, end, and 30-minute attendance reminders."), 12f, secondaryText, false))
        content.addView(hero)
        addSpace(10)

        val permissionCard = card().apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { openAlarmPermissions() }
        }
        permissionCard.addView(label(tr("STATUS IZIN ALARM LAYAR PENUH", "FULL-SCREEN ALARM PERMISSION"), 10f, secondaryText, true))
        addSpaceTo(permissionCard, 5)
        exactAlarmStatusText = label("", 12f, primaryText, true)
        fullScreenStatusText = label("", 12f, primaryText, true)
        permissionCard.addView(exactAlarmStatusText)
        addSpaceTo(permissionCard, 4)
        permissionCard.addView(fullScreenStatusText)
        content.addView(permissionCard)
        refreshStatus()
        addSpace(14)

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
            renderDashboard()
        }, LinearLayout.LayoutParams(dp(42), dp(38)))
        calendarHeader.addView(spaceView(6))
        calendarHeader.addView(actionButton("›", accent) {
            displayedMonth = displayedMonth.plusMonths(1)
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
        refreshStatus()
        addBottomNavigation()
        animateContentIn()
    }

    private fun renderSummaryScreen() {
        val allSchedules = ShiftPattern.entries.flatMap { pattern ->
            ShiftScheduleStore(this, pattern).getAllShifts().map { (date, code) -> Triple(pattern, date, code) }
        }.sortedWith(compareBy<Triple<ShiftPattern, LocalDate, String>> { it.second }.thenBy { it.first.id })
        val availableMonths = (allSchedules.map { YearMonth.from(it.second) } + YearMonth.now())
            .distinct().sortedDescending()
        if (summaryPeriod != "ALL" && availableMonths.none { it.toString() == summaryPeriod }) summaryPeriod = "ALL"
        val filtered = if (summaryPeriod == "ALL") allSchedules else
            allSchedules.filter { YearMonth.from(it.second).toString() == summaryPeriod }

        val header = card()
        header.addView(label(tr("RINGKASAN & REKAP ABSEN", "SUMMARY & ATTENDANCE RECAP"), 12f, accent, true))
        addSpaceTo(header, 7)
        header.addView(label(tr("Data Pola 1 dan Pola 2 ditampilkan dengan identitas masing-masing.", "Pattern 1 and Pattern 2 data remain separately identified."), 12f, primaryText, true))
        addSpaceTo(header, 9)
        val periodSpinner = Spinner(this)
        val periodLabels = listOf(tr("Keseluruhan data", "All data")) + availableMonths.map {
            it.format(DateTimeFormatter.ofPattern("MMMM yyyy", currentLocale()))
        }
        periodSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, periodLabels)
        val selectedPeriodIndex = if (summaryPeriod == "ALL") 0 else
            availableMonths.indexOfFirst { it.toString() == summaryPeriod }.let { if (it < 0) 0 else it + 1 }
        periodSpinner.setSelection(selectedPeriodIndex)
        periodSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val next = if (position == 0) "ALL" else availableMonths[position - 1].toString()
                if (next != summaryPeriod) {
                    summaryPeriod = next
                    renderDashboard()
                }
            }
        }
        header.addView(periodSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        content.addView(header)
        addSpace(12)

        val summaryCard = card()
        summaryCard.addView(label(tr("RINGKASAN JADWAL", "SCHEDULE SUMMARY"), 11f, accent, true))
        addSpaceTo(summaryCard, 6)
        summaryCard.addView(label("${filtered.size} " + tr("hari dinas terjadwal", "scheduled duty days"), 16f, primaryText, true))
        addSpaceTo(summaryCard, 9)
        ShiftPattern.entries.forEach { pattern ->
            val rows = filtered.filter { it.first == pattern }
            summaryCard.addView(label("${pattern.title}  •  ${rows.size} " + tr("hari", "days"), 12f, primaryText, true))
            rows.groupingBy { it.third }.eachCount().toSortedMap().forEach { (code, count) ->
                summaryCard.addView(label("   $code  •  $count " + tr("hari", "days"), 11f, secondaryText, false))
            }
        }
        content.addView(summaryCard)
        addSpace(10)

        val attendanceCard = card()
        attendanceCard.addView(label(tr("REKAP ABSEN", "ATTENDANCE RECAP"), 11f, accent, true))
        addSpaceTo(attendanceCard, 5)
        attendanceCard.addView(label(tr("Jumlah hari dinas terjadwal berdasarkan pola dan kode shift. Ini bukan catatan check-in kehadiran aktual.", "Scheduled duty days by pattern and shift code. This is not a record of actual check-in attendance."), 11f, secondaryText, false))
        addSpaceTo(attendanceCard, 8)
        if (filtered.isEmpty()) {
            attendanceCard.addView(label(tr("Tidak ada data pada periode ini.", "No data for this period."), 12f, secondaryText, false))
        } else {
            filtered.forEach { (pattern, date, code) ->
                val shift = ShiftDefinitions.find(code, pattern)
                val prefs = AlarmPreferences(this, pattern)
                val start = shift?.let { prefs.getStartAlarmTime(date, it.startTime) }?.toString() ?: "--:--"
                val end = shift?.let { prefs.getEndAlarmTime(date, it.endTime) }?.toString() ?: "--:--"
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                }
                row.addView(label(date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", currentLocale())), 11f, primaryText, true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(label(pattern.title, 10f, secondaryText, false))
                row.addView(label("  $code  $start–$end", 10f, accent, true))
                attendanceCard.addView(row)
                attendanceCard.addView(View(this).apply {
                    setBackgroundColor(if (darkMode) Color.rgb(43, 57, 76) else Color.rgb(229, 234, 241))
                }, LinearLayout.LayoutParams(-1, dp(1)))
            }
        }
        content.addView(attendanceCard)
    }

        val summaryCard = card()
        summaryCard.addView(label(tr("TOTAL JADWAL", "TOTAL SCHEDULES"), 11f, accent, true))
        addSpaceTo(summaryCard, 6)
        summaryCard.addView(label(schedules.size.toString() + if (language == "en") " saved dates" else " tanggal tersimpan", 15f, primaryText, true))
        addSpaceTo(summaryCard, 12)
        if (schedules.isEmpty()) {
            summaryCard.addView(label(tr("Belum ada jadwal. Tambahkan jadwal melalui halaman Home.", "No schedules yet. Add one from the Home page."), 13f, secondaryText, false))
        } else {
            summaryCard.addView(label(tr("REKAP PER JENIS SHIFT", "SHIFTS BY TYPE"), 10f, secondaryText, true))
            addSpaceTo(summaryCard, 5)
            schedules.values.groupingBy { it }.eachCount().toSortedMap().forEach { (code, count) ->
                summaryCard.addView(label("$code   •   $count " + if (language == "en") "days" else "hari", 13f, primaryText, false))
            }
            addSpaceTo(summaryCard, 12)
            summaryCard.addView(label(tr("DAFTAR JADWAL", "SCHEDULE LIST"), 10f, secondaryText, true))
            schedules.forEach { (date, code) ->
                val shift = ShiftDefinitions.find(code, activePattern)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(9), 0, dp(9))
                }
                val dateText = label(date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", currentLocale())), 13f, primaryText, true)
                row.addView(dateText, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(label(code, 13f, accent, true))
                val startShown = shift?.let { alarmPreferences.getStartAlarmTime(date, it.startTime) }?.toString() ?: "--:--"
                val endShown = shift?.let { alarmPreferences.getEndAlarmTime(date, it.endTime) }?.toString() ?: "--:--"
                row.addView(label("   $startShown–$endShown", 11f, secondaryText, false))
                row.setOnClickListener {
                    selectedDate = date
                    displayedMonth = YearMonth.from(date)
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

        // Shift schedule pattern selection belongs in Profile.
        val schedulePatternCard = card().apply { setPadding(dp(12), dp(11), dp(12), dp(11)) }
        schedulePatternCard.addView(label(tr("PENGATURAN JADWAL", "SCHEDULE SETTINGS"), 11f, accent, true))
        addSpaceTo(schedulePatternCard, 5)
        schedulePatternCard.addView(label(tr("Pilih sistem pola dinas yang digunakan. Data setiap pola disimpan terpisah.", "Choose the shift pattern in use. Each pattern keeps its own saved data."), 11f, secondaryText, false))
        addSpaceTo(schedulePatternCard, 9)
        listOf(ShiftPattern.ONE, ShiftPattern.TWO).forEach { option ->
            val selected = activePattern == option
            val choice = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = rounded(if (selected) {
                    if (darkMode) Color.rgb(28, 55, 77) else Color.rgb(231, 243, 250)
                } else cardColor, 13)
                if (selected) {
                    background = GradientDrawable().apply {
                        setColor(if (darkMode) Color.rgb(28, 55, 77) else Color.rgb(231, 243, 250))
                        cornerRadius = dp(13).toFloat()
                        setStroke(dp(2), accent)
                    }
                }
                addView(label(option.title, 14f, primaryText, true), LinearLayout.LayoutParams(0, -2, 1f))
                addView(label(if (selected) "✓ AKTIF" else "PILIH", 10f, if (selected) accent else secondaryText, true))
                setOnClickListener { if (!selected) changePattern(option) }
            }
            schedulePatternCard.addView(choice, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
            })
            val codes = ShiftDefinitions.all(option).joinToString("  •  ") { it.code }
            schedulePatternCard.addView(label(codes, 10f, secondaryText, false))
            if (option == ShiftPattern.ONE) addSpaceTo(schedulePatternCard, 7)
        }
        content.addView(schedulePatternCard)
        addSpace(8)

        // 1) Appearance: compact controls, built-in wallpapers only.
        val appearance = card().apply { setPadding(dp(12), dp(10), dp(12), dp(10)) }
        appearance.addView(label(tr("TAMPILAN", "APPEARANCE"), 11f, accent, true))
        addSpaceTo(appearance, 5)
        val appearanceGrid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        addProfileTile(appearanceGrid, if (darkMode) "☼" else "☾",
            if (darkMode) tr("MODE TERANG", "LIGHT MODE") else tr("MODE GELAP", "DARK MODE"), accent) { toggleAppearanceMode() }
        addProfileTile(appearanceGrid, "◈", tr("WARNA TEMA", "THEME COLOR"), accent) { openThemeSettings() }
        addProfileTile(appearanceGrid, "▧", tr("Wallpaper bawaan", "BUILT-IN WALLPAPER"), secondaryText) { openWallpaperSettings() }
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
        val languageOptions = arrayOf("🇮🇩  Indonesia", "🇬🇧  English")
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
        addProfileTile(alarmGrid, "◷", tr("IZIN ALARM", "ALARM PERMISSIONS"), Color.rgb(43, 145, 119)) { openAlarmPermissions() }
        alarmCard.addView(alarmGrid)
        content.addView(alarmCard)

        val version = label("VERSI APK  •  Shift Alarm v${BuildConfig.VERSION_NAME}", 9f, secondaryText, true).apply { gravity = Gravity.CENTER }
        content.addView(version, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        content.addView(label("© 2026 mahendradba", 9f, secondaryText, false).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
    }

    private fun addProfileTile(grid: GridLayout, symbol: String, title: String, tileColor: Int, action: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(6), dp(7), dp(6)); background = rounded(cardColor, 12)
            isClickable = true; isFocusable = true
            setOnClickListener {
                animate().scaleX(0.97f).scaleY(0.97f).alpha(0.88f).setDuration(65)
                    .withEndAction {
                        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(115).start()
                        action()
                    }.start()
            }
        }
        tile.addView(label(symbol, 22f, tileColor, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(27), dp(32)))
        tile.addView(label(title, 10.5f, primaryText, true).apply { gravity = Gravity.CENTER_VERTICAL },
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        grid.addView(tile, GridLayout.LayoutParams().apply {
            width = 0; height = dp(52); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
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
                background = rounded(
                    if (selected) accent else Color.TRANSPARENT, 14
                )
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (currentTab != key) {
                        animate().scaleX(0.96f).scaleY(0.96f).setDuration(65)
                            .withEndAction {
                                currentTab = key
                                renderDashboard()
                            }.start()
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
            if (selected) {
                item.alpha = 0f
                item.scaleY = 0.92f
                item.animate().alpha(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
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
            val patternOneCode = ShiftScheduleStore(this, ShiftPattern.ONE).getShift(date)
            val patternTwoCode = ShiftScheduleStore(this, ShiftPattern.TWO).getShift(date)
            val hasAnyShift = patternOneCode != null || patternTwoCode != null
            val isSelected = date == selectedDate
            val isToday = date == LocalDate.now()
            val codeLines = buildList {
                patternOneCode?.let { add("P1 $it") }
                patternTwoCode?.let { add("P2 $it") }
            }
            val cell = TextView(this).apply {
                text = if (codeLines.isEmpty()) day.toString() else "$day\n${codeLines.joinToString(" · ")}"
                textSize = if (codeLines.isEmpty()) 13f else 8.5f
                setTextColor(if (isSelected || hasAnyShift) Color.WHITE else primaryText)
                gravity = Gravity.CENTER
                typeface = if (isSelected || isToday || hasAnyShift) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                val cellColor = when {
                    isSelected -> accent
                    patternOneCode != null && patternTwoCode != null -> Color.rgb(83, 104, 151)
                    patternOneCode != null -> shiftColor(patternOneCode)
                    patternTwoCode != null -> shiftColor(patternTwoCode)
                    else -> shiftColor(null)
                }
                background = rounded(cellColor, 10)
                setPadding(1, dp(2), 1, dp(2))
                setOnClickListener {
                    selectedDate = date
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
        val upcoming = store.getAllShifts().entries
            .filter { (date, _) -> !date.isBefore(LocalDate.now()) }
            .sortedBy { it.key }
            .firstOrNull()
        upcomingText.text = if (upcoming == null) {
            tr("Belum ada jadwal tersimpan", "No saved schedule yet")
        } else {
            val shift = ShiftDefinitions.find(upcoming.value, activePattern)
            val startTime = shift?.let { alarmPreferences.getStartAlarmTime(upcoming.key, it.startTime) }?.toString() ?: "--:--"
            "${upcoming.value}  •  ${upcoming.key.format(DateTimeFormatter.ofPattern("dd MMMM yyyy", currentLocale()))}\n${tr("Mulai", "Starts")} $startTime"
        }
    }

    private fun updateScheduleSummary() {
        val schedules = store.getAllShifts().toSortedMap()
        scheduleSummary.text = if (schedules.isEmpty()) {
            "Belum ada jadwal. Pilih tanggal pada kalender lalu simpan shift."
        } else {
            schedules.entries.joinToString("\n") { (date, code) ->
                val shift = ShiftDefinitions.find(code, activePattern)
                "${date.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale("id", "ID")))}   •   $code   •   ${shift?.startTime ?: ""}"
            }
        }
    }

    private fun saveSchedule() {
        val shift = ShiftDefinitions.all(activePattern).getOrNull(shiftSpinner.selectedItemPosition) ?: return
        val oldCode = store.getShift(selectedDate)
        try {
            if (oldCode != null) scheduler.cancelShift(selectedDate, oldCode)
            store.setShift(selectedDate, shift.code)
            if (scheduler.canScheduleExactAlarms()) {
                scheduler.scheduleShift(selectedDate, shift.code)
                Toast.makeText(this, tr("Jadwal ${shift.code} tersimpan dan alarm dijadwalkan.", "Schedule ${shift.code} saved and alarms scheduled."), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, tr("Jadwal tersimpan. Aktifkan izin alarm tepat.", "Schedule saved. Enable exact alarm permission."), Toast.LENGTH_LONG).show()
            }
            renderDashboard()
        } catch (e: Exception) {
            statusText.text = tr("Jadwal tersimpan, tetapi penjadwalan alarm gagal: ${e.message}", "Schedule saved, but alarm scheduling failed: ${e.message}")
        }
    }

    private fun removeSchedule() {
        val oldCode = store.getShift(selectedDate)
        if (oldCode == null) {
            Toast.makeText(this, tr("Tidak ada jadwal pada tanggal ini.", "No schedule on this date."), Toast.LENGTH_SHORT).show()
            return
        }
        scheduler.cancelShift(selectedDate, oldCode)
        store.removeShift(selectedDate)
        alarmPreferences.clearAlarmTime(selectedDate)
        Toast.makeText(this, tr("Jadwal berhasil dihapus.", "Schedule deleted."), Toast.LENGTH_SHORT).show()
        renderDashboard()
    }

    private fun refreshStatus() {
        val exactOk = scheduler.canScheduleExactAlarms()
        val fullScreenOk = canUseFullScreenAlarm()
        exactAlarmStatusText.text = if (exactOk) {
            tr("Izin alarm tepat: aktif", "Exact alarm permission: granted")
        } else {
            tr("Izin alarm tepat: belum aktif", "Exact alarm permission: not granted")
        }
        exactAlarmStatusText.setTextColor(primaryText)
        val fullScreenMessage = if (fullScreenOk) {
            tr("●  Izin tampilan alarm layar penuh: diizinkan", "●  Full-screen alarm display: allowed")
        } else {
            tr("●  Izin tampilan alarm layar penuh: belum diizinkan", "●  Full-screen alarm display: not allowed")
        }
        fullScreenStatusText.text = android.text.SpannableString(fullScreenMessage).apply {
            setSpan(
                android.text.style.ForegroundColorSpan(
                    if (fullScreenOk) Color.rgb(46, 190, 126) else Color.rgb(239, 83, 80)
                ),
                0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        fullScreenStatusText.setTextColor(primaryText)
    }

    private fun openAlarmTimePicker(alarmType: String) {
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
                        if (darkMode) Color.rgb(30, 48, 68) else Color.rgb(231, 240, 248)
                    } else Color.TRANSPARENT, 12)
                    val swatch = View(this@MainActivity).apply {
                        background = rounded(accents[index], 24)
                        elevation = dp(2).toFloat()
                    }
                    addView(swatch, LinearLayout.LayoutParams(dp(30), dp(30)))
                    addView(label(names[index], 13f, if (darkMode) Color.WHITE else primaryText, index == accentIndex),
                        LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
                    if (index == accentIndex) {
                        addView(label("✓  AKTIF", 10f, accents[index], true))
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
            .setTitle("Warna Tema")
            .setView(ScrollView(this).apply { addView(rows) })
            .setNegativeButton("Tutup", null)
            .create()
        dialog.show()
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
                if (scheduler.canScheduleExactAlarms()) {
                    store.getAllShifts().forEach { (date, code) ->
                        if (!date.isBefore(LocalDate.now())) runCatching { scheduler.scheduleShift(date, code) }
                    }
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
            store.getAllShifts().forEach { (date, code) ->
                if (!date.isBefore(LocalDate.now()) && scheduler.canScheduleExactAlarms()) {
                    runCatching { scheduler.scheduleShift(date, code) }
                }
            }
            renderDashboard()
        }
    }

    private fun animateContentIn() {
        content.animate().alpha(1f).translationY(0f)
            .setDuration(260)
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
            background = rounded(color, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minHeight = dp(54)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                animate().scaleX(0.97f).scaleY(0.97f).alpha(0.9f).setDuration(65)
                    .withEndAction {
                        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(115).start()
                        action()
                    }.start()
            }
        }

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun addSpace(height: Int) { content.addView(spaceView(height)) }
    private fun addSpaceTo(parent: LinearLayout, height: Int) { parent.addView(spaceView(height)) }
    private fun spaceView(height: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
