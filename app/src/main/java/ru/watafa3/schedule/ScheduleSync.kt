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

    fun syncCatalog(context: Context, onComplete: (Boolean) -> Unit = {}) {
        val appContext = context.applicationContext
        Thread {
            var success = false
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$SERVER/api/catalog").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 25000
                    setRequestProperty("Accept", "application/json")
                }
                if (connection.responseCode in 200..299) {
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val root = JSONObject(body)
                    val faculties = root.optJSONArray("faculties")
                    val entries = mutableListOf<CatalogGroup>()
                    if (faculties != null) {
                        for (i in 0 until faculties.length()) {
                            val faculty = faculties.getJSONObject(i)
                            val facultyName = faculty.optString("name")
                            val courses = faculty.optJSONArray("courses") ?: continue
                            for (j in 0 until courses.length()) {
                                val course = courses.getJSONObject(j)
                                val number = course.optInt("number")
                                val groups = course.optJSONArray("groups") ?: continue
                                for (k in 0 until groups.length()) {
                                    val group = groups.getJSONObject(k)
                                    val tracks = group.optJSONArray("tracks")
                                    val available = mutableListOf<String>()
                                    if (tracks != null) {
                                        for (n in 0 until tracks.length()) available.add(tracks.optString(n))
                                    }
                                    val subgroups = when {
                                        available.size > 1 -> buildList {
                                            if (available.contains("нулевой")) add("X")
                                            if (available.contains("обычный")) add("Y")
                                        }
                                        available.contains("нулевой") -> listOf("X")
                                        available.contains("обычный") -> listOf("Y")
                                        else -> listOf("Общая")
                                    }
                                    entries.add(CatalogGroup(facultyName, number, group.optString("name"), subgroups))
                                }
                            }
                        }
                    }
                    if (entries.isNotEmpty()) {
                        ScheduleDatabase(appContext).replaceCatalog(entries)
                        success = true
                    }
                }
            } catch (_: Exception) {
                // Keep the last downloaded catalog when the network is unavailable.
            } finally {
                connection?.disconnect()
            }
            Handler(Looper.getMainLooper()).post { onComplete(success) }
        }.start()
    }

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
