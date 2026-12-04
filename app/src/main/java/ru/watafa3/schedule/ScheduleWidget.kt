package ru.watafa3.schedule
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class ScheduleWidget:AppWidgetProvider() {
    override fun onReceive(c:Context,i:Intent) {
        super.onReceive(c,i)
        if(i.action==ACTION_TOGGLE) {
            val p=c.getSharedPreferences("widget",Context.MODE_PRIVATE)
            p.edit().putBoolean("tomorrow",!p.getBoolean("tomorrow",false)).apply()
            val m=AppWidgetManager.getInstance(c)
            m.getAppWidgetIds(ComponentName(c,ScheduleWidget::class.java)).forEach { update(c,m,it) }
        }
    }
    override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray) { ids.forEach { update(c,m,it) } }
    private fun update(c:Context,m:AppWidgetManager,id:Int) {
        val next=c.getSharedPreferences("widget",Context.MODE_PRIVATE).getBoolean("tomorrow",false)
        val d=LocalDate.now().plusDays(if(next)1 else 0)
        val day=d.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale("ru")))
        val ls=Lessons.forDate(d)
        val body=if(ls.isEmpty())"Пар нет" else ls.take(4).joinToString("\n") { "${it.time}  ${it.name}\nауд. ${it.room}" }
        val v=RemoteViews(c.packageName,R.layout.widget_layout)
        v.setTextViewText(R.id.day,(if(next)"ЗАВТРА · " else "СЕГОДНЯ · ")+day)
        v.setTextViewText(R.id.lessons,body)
        v.setTextViewText(R.id.toggle,if(next)"← Сегодня" else "Завтра →")
        val t=PendingIntent.getBroadcast(c,id,Intent(c,ScheduleWidget::class.java).setAction(ACTION_TOGGLE),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        v.setOnClickPendingIntent(R.id.toggle,t)
        val o=PendingIntent.getActivity(c,id+1000,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        v.setOnClickPendingIntent(R.id.widget_root,o)
        m.updateAppWidget(id,v)
    }
    companion object { const val ACTION_TOGGLE="ru.watafa3.schedule.TOGGLE_DAY" }
}
