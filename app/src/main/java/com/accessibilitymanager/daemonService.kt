package com.accessibilitymanager

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

public class daemonService : Service() {

    private lateinit var sp: SharedPreferences
    private lateinit var notification: Notification.Builder
    private lateinit var notificationManager: NotificationManager
    private lateinit var pm: PackageManager
    private var accessibilityServiceInfoList: List<AccessibilityServiceInfo> = emptyList()
    private var allServicesSet: MutableSet<ComponentName> = mutableSetOf()
    private var daemonSet: MutableSet<ComponentName> = mutableSetOf()
    private var enabledSet: MutableSet<ComponentName> = mutableSetOf()
    private var isRegistered = false
    private lateinit var mContentOb: ContentObserver

    private val myReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            doDaemon()
        }
    }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "daemon") {
            daemonSet = getServicesSetFromString(sp.getString("daemon", null))
        }
    }

    private fun getEnabledServicesFromSettings(): MutableSet<ComponentName> {
        return getServicesSetFromString(Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    }

    private fun getServicesSetFromString(s: String?): MutableSet<ComponentName> {
        val set = mutableSetOf<ComponentName>()
        if (s == null || s.isEmpty()) return set
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(s)
        while (splitter.hasNext()) {
            val cn = ComponentName.unflattenFromString(splitter.next())
            if (cn != null) set.add(cn)
        }
        return set
    }

    private fun joinComponentNames(set: Iterable<ComponentName>): String {
        val sb = StringBuilder()
        for (cn in set) {
            sb.append(cn.flattenToString()).append(":")
        }
        var s = sb.toString()
        if (s.endsWith(":")) s = s.substring(0, s.length - 1)
        return s
    }

    private fun doDaemon() {
        if (Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 0) {
            Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }
        val current = getEnabledServicesFromSettings()
        if (current == enabledSet) return
        enabledSet.clear()
        enabledSet.addAll(daemonSet)
        enabledSet.addAll(current)
        val names = StringBuilder()
        for (cn in daemonSet) {
            if (current.contains(cn)) continue
            var appInfo = ApplicationInfo()
            try {
                appInfo = pm.getApplicationInfo(cn.packageName, PackageManager.GET_META_DATA)
            } catch (ignored: PackageManager.NameNotFoundException) {
            }
            val label = try {
                appInfo.loadLabel(pm).toString()
            } catch (t: Throwable) {
                cn.packageName
            }
            names.append(" ").append(label)
        }
        if (names.length > 0) {
            Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, joinComponentNames(enabledSet))
            if (sp.getBoolean("toast", true)) {
                Toast.makeText(this, "保活$names", Toast.LENGTH_SHORT).show()
            }
            notification.setContentText(names.toString() + SimpleDateFormat("时间：H:mm ss秒", Locale.getDefault()).format(Calendar.getInstance().time)).setContentTitle("已保活以下无障碍服务：")
            notificationManager.notify(1, notification.build())
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onCreate() {
        super.onCreate()
        accessibilityServiceInfoList = (applicationContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).getInstalledAccessibilityServiceList() ?: emptyList()
        allServicesSet = mutableSetOf()
        for (info in accessibilityServiceInfoList) {
            val resolveInfo = info.resolveInfo
            allServicesSet.add(ComponentName(resolveInfo.serviceInfo.packageName, resolveInfo.serviceInfo.name))
        }
        sp = getSharedPreferences("data", 0)
        daemonSet = getServicesSetFromString(sp.getString("daemon", null))
        daemonSet.retainAll(allServicesSet)
        if (daemonSet.isEmpty()) {
            stopSelf()
            return
        }
        sp.edit().putString("daemon", joinComponentNames(daemonSet)).apply()
        pm = packageManager
        enabledSet = getEnabledServicesFromSettings()
        mContentOb = object : ContentObserver(Handler()) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                doDaemon()
            }
        }
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, mContentOb)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED), false, mContentOb)
        val filter = IntentFilter()
        filter.addAction(Intent.ACTION_SCREEN_ON)
        filter.addAction(Intent.ACTION_USER_PRESENT)
        registerReceiver(myReceiver, filter)
        sp.registerOnSharedPreferenceChangeListener(listener)
        isRegistered = true
        Toast.makeText(this, "启动保活", Toast.LENGTH_SHORT).show()
        val title = sp.getString("title", "无障碍管理器") ?: "无障碍管理器"
        val content = sp.getString("content", "保活消息通知") ?: "保活消息通知"
        notification = Notification.Builder(this).setContentTitle(title).setContentText(content)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            notification
                .setColor(getColor(R.color.bg))
                .setSmallIcon(Icon.createWithResource(this, R.drawable.tile))
                .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationChannel = NotificationChannel("daemon", "保活无障碍", NotificationManager.IMPORTANCE_DEFAULT)
            notificationChannel.enableLights(false)
            notificationChannel.setShowBadge(false)
            notificationChannel.lockscreenVisibility = Notification.VISIBILITY_SECRET
            notificationManager.createNotificationChannel(notificationChannel)
            notification.setChannelId("daemon")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        startForeground(1, notification.build())
        doDaemon()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isRegistered) return
        isRegistered = false
        unregisterReceiver(myReceiver)
        sp.unregisterOnSharedPreferenceChangeListener(listener)
        contentResolver.unregisterContentObserver(mContentOb)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(Intent(this, daemonService::class.java))
        } else {
            startService(Intent(this, daemonService::class.java))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return super.onStartCommand(intent, flags, startId)
    }
}