package com.example.screentimetracker

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Calendar
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var tvTotal: TextView
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvTotal = findViewById(R.id.tvTotalTime)
        tvStatus = findViewById(R.id.tvStatus)
        val btnGrant = findViewById<Button>(R.id.btnGrantPermission)
        val btnRefresh = findViewById<Button>(R.id.btnRefresh)

        btnGrant.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        btnRefresh.setOnClickListener {
            updateUsage()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUsage()
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun updateUsage() {
        if (!hasUsageAccess()) {
            tvStatus.text = "Немає дозволу на доступ до статистики.\nНатисніть кнопку нижче, щоб надати його."
            tvTotal.text = "--:--"
            return
        }
        tvStatus.text = "Дозвіл надано"

        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

        // Start of the current calendar day
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val startTime = calendar.timeInMillis
        val endTime = System.currentTimeMillis()

        val totalTimeMillis = calculateForegroundTime(usm, startTime, endTime)

        val hours = TimeUnit.MILLISECONDS.toHours(totalTimeMillis)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(totalTimeMillis) % 60

        tvTotal.text = String.format("%02d:%02d", hours, minutes)
    }

    /**
     * Walks raw usage events (ACTIVITY_RESUMED / ACTIVITY_PAUSED) between
     * startTime and endTime and sums up the total time any app spent in
     * the foreground. This is more accurate than UsageStats.getTotalTimeInForeground
     * aggregates, which can behave oddly across the exact day boundary.
     */
    private fun calculateForegroundTime(
        usm: UsageStatsManager,
        startTime: Long,
        endTime: Long
    ): Long {
        val events = usm.queryEvents(startTime, endTime)
        val foregroundStart = HashMap<String, Long>()
        var totalTimeMillis = 0L
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    foregroundStart[event.packageName] = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val start = foregroundStart.remove(event.packageName)
                    if (start != null && event.timeStamp > start) {
                        totalTimeMillis += (event.timeStamp - start)
                    }
                }
            }
        }
        // Any app still in the foreground right now: count up to "endTime"
        for ((_, start) in foregroundStart) {
            if (endTime > start) {
                totalTimeMillis += (endTime - start)
            }
        }
        return totalTimeMillis
    }
}
