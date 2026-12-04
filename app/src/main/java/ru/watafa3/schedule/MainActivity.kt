package ru.watafa3.schedule

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private var offset = 0
    private val prefs by lazy { getSharedPreferences("pick_settings", Context.MODE_PRIVATE) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 22): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(10, 10, 12)
        window.navigationBarColor = Color.rgb(10, 10, 12)
        if (prefs.getString("group", null) == "46") prefs.edit().putString("group", "1-46").apply()
        ScheduleRefreshWorker.schedule(this)
        showSchedule()
        ScheduleSync.syncCatalog(this) {
            ScheduleSync.syncSelected(this) { updated ->
                if (updated) {
                    refreshWidgets()
                    showSchedule()
                }
            }
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun base(title: String): LinearLayout {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(10, 10, 12)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        scroll.addView(root)
        root.addView(label("Pick", 18f, Color.WHITE, true))
        root.addView(label(title, 30f, Color.WHITE, true))
        root.addView(label("ТВОЁ РАСПИСАНИЕ · ИГЭУ", 10f, 0xFF85858D.toInt(), true))
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(0xFF202024.toInt(), 0x33FFFFFF)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val activeTab = when (title) { "Расписание" -> 0; "Моя группа" -> 1; else -> 2 }
        listOf("Расписание", "Выбор", "Виджет").forEachIndexed { index, text ->
            val b = TextView(this).apply {
                this.text = text; gravity = Gravity.CENTER; textSize = 12f
                setTextColor(if (index == activeTab) Color.BLACK else 0xFFB8B8BE.toInt())
                if (index == activeTab) background = shape(Color.WHITE, radius = 14)
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setOnClickListener { when(index) { 0 -> showSchedule(); 1 -> showSelection(); else -> showWidgetSettings() } }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18); bottomMargin = dp(18) })
        setContentView(scroll)
        return root
    }

    private fun showSchedule() {
        val date = LocalDate.now().plusDays(offset.toLong())
        val root = base("Расписание")
        val faculty = prefs.getString("faculty", "ИВТФ") ?: "ИВТФ"
        val group = prefs.getString("group", "1-46") ?: "1-46"
        val subgroup = prefs.getString("subgroup", "X") ?: "X"
        val course = prefs.getString("course", "1") ?: "1"
        root.addView(label("$faculty  ·  $course курс · $group  ·  подгруппа $subgroup", 14f, 0xFFB8B8BE.toInt()))
        val switcher = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = shape(0xFF222226.toInt(), 0x44FFFFFF)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        listOf("Сегодня", "Завтра").forEachIndexed { i, t ->
            val b = TextView(this).apply {
                text = t; gravity = Gravity.CENTER; textSize = 14f
                setTextColor(if (offset == i) Color.BLACK else Color.WHITE)
                setTypeface(typeface, Typeface.BOLD); setPadding(dp(12), dp(12), dp(12), dp(12))
                if (offset == i) background = shape(Color.WHITE, radius = 15)
                setOnClickListener { offset = i; showSchedule() }
            }
            switcher.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(switcher, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16); bottomMargin = dp(16) })
        root.addView(label(date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru"))).replaceFirstChar { it.uppercase() }, 17f, Color.WHITE, true))
        val database = ScheduleDatabase(this)
        val courseNumber = course.toIntOrNull() ?: 1
        val lessons = database.lessonsFor(date, faculty, courseNumber, group, subgroup)
        val hasSchedule = database.hasLessonsForGroup(faculty, courseNumber, group, subgroup)
        if (lessons.isEmpty() && !hasSchedule) {
            root.addView(label("Для этой группы пока нет сохранённого расписания. Подключись к интернету и обнови данные.", 14f, 0xFFBDBDC4.toInt()))
            return
        }
        if (lessons.isEmpty()) root.addView(label("На этот день пар нет", 15f, 0xFFBDBDC4.toInt()))
        lessons.forEach { lesson ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; background = shape(0xFF1D1D21.toInt(), 0x2AFFFFFF, 18)
                setPadding(dp(15), dp(13), dp(15), dp(13)); gravity = Gravity.CENTER_VERTICAL
            }
            card.addView(TextView(this).apply {
                text = lesson.time.replace("–", "\n"); textSize = 13f; setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; minWidth = dp(66)
            })
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            info.addView(label(lesson.name, 14f, Color.WHITE, true))
            info.addView(label("${lesson.kind} · ${lesson.teacher}", 12f, 0xFFB7B7BD.toInt()))
            if (prefs.getBoolean("show_room", true)) info.addView(label("Аудитория ${lesson.room}", 12f, 0xFF85858D.toInt()))
            card.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
    }

    private fun addSpinner(root: LinearLayout, title: String, values: List<String>, selected: String, save: (String) -> Unit) {
        root.addView(label(title, 14f, 0xFFBEBEC4.toInt(), true))
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, values)
            background = shape(0xFF242428.toInt(), 0x44FFFFFF, 15)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setSelection(values.indexOf(selected).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { save(values[position]) }
            }
        }
        root.addView(spinner, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(7); bottomMargin = dp(16) })
    }

    private fun showSelection() {
        val root = base("Моя группа")
        root.addView(label("Выбери параметры расписания", 14f, 0xFFB8B8BE.toInt()))
        val faculties = listOf("ИВТФ", "ИФФ", "ТЭФ", "ФЭУ", "ЭМФ", "ЭЭФ")
        val faculty = prefs.getString("faculty", "ИВТФ") ?: "ИВТФ"
        addSpinner(root, "Факультет", faculties, faculty) {
            if (prefs.getString("faculty", "ИВТФ") != it) {
                prefs.edit().putString("faculty", it).apply()
                showSelection()
            }
        }

        val courses = listOf("1", "2", "3", "4")
        val course = prefs.getString("course", "1") ?: "1"
        addSpinner(root, "Курс", courses, course) {
            if (prefs.getString("course", "1") != it) {
                prefs.edit().putString("course", it).apply()
                showSelection()
            }
        }

        val database = ScheduleDatabase(this)
        val courseNumber = course.toIntOrNull() ?: 1
        val groups = database.groupsFor(faculty, courseNumber)
        var group = prefs.getString("group", "1-46") ?: "1-46"
        if (groups.isNotEmpty()) {
            if (group !in groups) {
                group = groups.first()
                prefs.edit().putString("group", group).apply()
            }
            addSpinner(root, "Группа", groups, group) {
                if (prefs.getString("group", "") != it) {
                    prefs.edit().putString("group", it).apply()
                    showSelection()
                }
            }
            val subgroups = database.subgroupsFor(faculty, courseNumber, group).ifEmpty { listOf("Общая") }
            var subgroup = prefs.getString("subgroup", "X") ?: "X"
            if (subgroup !in subgroups) {
                subgroup = subgroups.first()
                prefs.edit().putString("subgroup", subgroup).apply()
            }
            addSpinner(root, "Подгруппа", subgroups, subgroup) {
                prefs.edit().putString("subgroup", it).apply()
            }
        } else {
            root.addView(label("Каталог групп ещё не загружен. Открой приложение с интернетом для синхронизации.", 13f, 0xFFB8B8BE.toInt()))
        }
        root.addView(label("Каталог и расписание синхронизируются с Потоком и сохраняются на устройстве для работы без интернета.", 12f, 0xFF8F8F97.toInt()))
        val apply = TextView(this).apply {
            text = "Применить"; gravity = Gravity.CENTER; textSize = 15f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK); background = shape(Color.WHITE, radius = 18); setPadding(0, dp(15), 0, dp(15))
            setOnClickListener {
                showSchedule()
                ScheduleSync.syncSelected(this@MainActivity) { updated ->
                    if (updated) {
                        refreshWidgets()
                        showSchedule()
                    }
                }
            }
        }
        root.addView(apply, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        val openPotok = TextView(this).apply {
            text = "Открыть Поток"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(0, dp(14), 0, dp(14))
            setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://свойпоток.рф/расписание/"))) }
        }
        root.addView(openPotok)
    }

    private fun showWidgetSettings() {
        val root = base("Виджет Pick")
        root.addView(label("Внешний вид и содержимое", 14f, 0xFFB8B8BE.toInt()))
        val styles = listOf("Стекло", "Тёмный", "Светлый", "Чёрный", "Прозрачный")
        addSpinner(root, "Стиль карточек", styles, prefs.getString("widget_style", "Стекло") ?: "Стекло") {
            prefs.edit().putString("widget_style", it).apply()
        }
        fun toggle(title: String, key: String, default: Boolean) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(label(title, 15f, Color.WHITE), LinearLayout.LayoutParams(0, -2, 1f))
            val sw = Switch(this).apply { isChecked = prefs.getBoolean(key, default) }
            sw.setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
            row.addView(sw)
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        }
        toggle("Показывать аудитории", "show_room", true)
        toggle("Показывать преподавателя", "show_teacher", true)
        toggle("Показывать тип занятия", "show_kind", true)
        toggle("Показывать время", "show_time", true)
        val save = TextView(this).apply {
            text = "Сохранить настройки"; gravity = Gravity.CENTER; textSize = 15f; setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK); background = shape(Color.WHITE, radius = 18); setPadding(0, dp(15), 0, dp(15))
            setOnClickListener { refreshWidgets(); Toast.makeText(this@MainActivity, "Настройки сохранены", Toast.LENGTH_SHORT).show() }
        }
        root.addView(save, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })
        root.addView(label("Размер меняется прямо на главном экране: зажми виджет и потяни за край. На больших размерах появится больше деталей.", 12f, 0xFF8F8F97.toInt()))
    }

    private fun refreshWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, ScheduleWidget::class.java))
        manager.notifyAppWidgetViewDataChanged(ids, R.id.lessons)
        ids.forEach { ScheduleWidget.updateOne(this, manager, it) }
    }
}
