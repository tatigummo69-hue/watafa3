package ru.watafa3.schedule

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

object ScheduleSync {
    private const val SERVER = "https://pick-server.onrender.com"

    fun syncSelected(context: Context, onComplete: (Boolean) -> Unit = {}) {
        val appContext = context.applicationContext
        Thread {
            var success = false
            var connection: HttpURLConnection? = null
            try {
                val prefs = appContext.getSharedPreferences("pick_settings", Context.MODE_PRIVATE)
                val faculty = prefs.getString("faculty", "ИВТФ") ?: "ИВТФ"
                val course = prefs.getString("course", "1")?.toIntOrNull() ?: 1
                val group = prefs.getString("group", "1-46") ?: "1-46"
                val subgroup = prefs.getString("subgroup", "X") ?: "X"
                fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
                val address = "$SERVER/api/schedule?faculty=${enc(faculty)}&course=$course&group=${enc(group)}&subgroup=${enc(subgroup)}"
                connection = (URL(address).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 35000
                    setRequestProperty("Accept", "application/json")
                }
                if (connection.responseCode in 200..299) {
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val root = JSONObject(body)
                    if (root.optBoolean("ok")) {
                        val array = root.optJSONArray("lessons")
                        val rows = mutableListOf<DatedLesson>()
                        if (array != null) {
                            for (i in 0 until array.length()) {
                                val item = array.getJSONObject(i)
                                val date = item.optString("date")
                                if (date.length == 10) {
                                    rows.add(DatedLesson(date, Lesson(
                                        item.optString("time"),
                                        item.optString("name"),
                                        item.optString("kind"),
                                        item.optString("teacher"),
                                        item.optString("room")
                                    )))
                                }
                            }
                        }
                        if (rows.isNotEmpty()) {
                            ScheduleDatabase(appContext).replaceSchedule(faculty, course, group, subgroup, rows)
                            success = true
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep the last known local schedule when the network is unavailable.
            } finally {
                connection?.disconnect()
            }
            Handler(Looper.getMainLooper()).post { onComplete(success) }
        }.start()
    }
}
