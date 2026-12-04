package ru.watafa3.schedule
import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity:Activity() {
    private var offset=0
    override fun onCreate(savedInstanceState:Bundle?) { super.onCreate(savedInstanceState); render() }
    private fun render() {
        val d=LocalDate.now().plusDays(offset.toLong())
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(22,28,22,28); setBackgroundColor(Color.rgb(16,16,18)) }
        fun add(t:String,s:Float,c:Int,b:Boolean=false) { root.addView(TextView(this).apply { text=t; textSize=s; setTextColor(c); if(b)setTypeface(null,android.graphics.Typeface.BOLD); setPadding(0,9,0,9) }) }
        add("WATAFA3 · ИВТФ 1-46 / X",18f,Color.WHITE,true)
        add((if(offset==0)"СЕГОДНЯ" else "ЗАВТРА")+" · "+d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",Locale("ru"))),15f,Color.LTGRAY,true)
        val ls=Lessons.forDate(d)
        if(ls.isEmpty()) add("Пар нет",17f,Color.WHITE) else ls.forEach { add(it.line(),14f,Color.WHITE) }
        add("Нажми экран, чтобы переключить день",12f,Color.GRAY)
        root.setOnClickListener { offset=if(offset==0)1 else 0; render() }
        setContentView(root)
    }
}
