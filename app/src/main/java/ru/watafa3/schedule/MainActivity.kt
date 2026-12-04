package ru.watafa3.schedule

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private var offset = 0
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Int, stroke: Int = Color.TRANSPARENT, radius: Int = 22): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(12, 12, 14)
        window.navigationBarColor = Color.rgb(12, 12, 14)
        render()
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun render() {
        val date = LocalDate.now().plusDays(offset.toLong())
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(12, 12, 14)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }
        scroll.addView(root)
        root.addView(label("WATAFA3", 13f, Color.LTGRAY, true))
        root.addView(label("Расписание", 31f, Color.WHITE, true))
        root.addView(label("ИВТФ  ·  1–46  ·  подгруппа X", 14f, 0xFFB8B8BE.toInt()))
        val switcher = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = shape(0xFF222226.toInt(), 0x44FFFFFF)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        fun dayButton(text: String, selected: Boolean, click: () -> Unit): TextView =
            TextView(this).apply {
                this.text = text; textSize = 14f; gravity = Gravity.CENTER
                setTextColor(if (selected) Color.BLACK else 0xFFDDDDE2.toInt())
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                if (selected) background = shape(Color.WHITE, radius = 15)
                setOnClickListener { click() }
            }
        switcher.addView(dayButton("Сегодня", offset == 0) { offset = 0; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        switcher.addView(dayButton("Завтра", offset == 1) { offset = 1; render() }, LinearLayout.LayoutParams(0, -2, 1f))
        val switchParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22); bottomMargin = dp(18) }
        root.addView(switcher, switchParams)

        val dateText = date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru")))
        root.addView(label(dateText.replaceFirstChar { it.uppercase() }, 17f, Color.WHITE, true))
        root.addView(label(if (Lessons.forDate(date).isEmpty()) "Свободный день" else "${Lessons.forDate(date).size} пары по расписанию", 13f, 0xFF9B9BA2.toInt()))

        val lessons = Lessons.forDate(date)
        if (lessons.isEmpty()) {
            val empty = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = shape(0xFF1D1D21.toInt(), 0x33FFFFFF)
                setPadding(dp(18), dp(34), dp(18), dp(34))
            }
            empty.addView(label("Сегодня можно выдохнуть", 17f, Color.WHITE, true))
            empty.addView(label("Занятий по расписанию нет", 13f, 0xFFAAAAAF.toInt()))
            root.addView(empty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        } else lessons.forEachIndexed { index, lesson ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = shape(0xFF1D1D21.toInt(), 0x2AFFFFFF, 18)
                setPadding(dp(15), dp(13), dp(15), dp(13))
                gravity = Gravity.CENTER_VERTICAL
            }
            val time = TextView(this).apply {
                text = lesson.time.replace("–", "\n"); textSize = 13f
                setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER; minWidth = dp(66)
            }
            card.addView(time)
            val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            info.addView(label(lesson.name, 14f, Color.WHITE, true))
            info.addView(label("${lesson.kind}  ·  ${lesson.teacher}", 12f, 0xFFB7B7BD.toInt()))
            info.addView(label("Аудитория ${lesson.room}", 12f, 0xFF85858D.toInt()))
            card.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        root.addView(label("Нажми «Сегодня» или «Завтра», чтобы сменить день", 12f, 0xFF77777E.toInt()).apply {
            setPadding(0, dp(22), 0, 0)
        })
        setContentView(scroll)
    }
}
