package com.accessibilitymanager

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.elegantgeek.egui.ext.EgTheme
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.DataOutputStream

private data class ServiceItem(
    val info: AccessibilityServiceInfo,
    val component: ComponentName,
    val icon: Drawable?,
    val appLabel: String?,
    val serviceLabel: String?,
    val title: String,
    val description: String,
)

class MainActivity : ComponentActivity() {

    private lateinit var sp: SharedPreferences

    private var services by mutableStateOf<List<ServiceItem>>(emptyList())
    private var daemonSet by mutableStateOf<Set<ComponentName>>(emptySet())
    private var enabledSet by mutableStateOf<Set<ComponentName>>(emptySet())
    private var topList by mutableStateOf<List<ComponentName>>(emptyList())

    private var prefBoot by mutableStateOf(true)
    private var prefToast by mutableStateOf(true)
    private var prefHide by mutableStateOf(true)

    private var showSettings by mutableStateOf(false)
    private var showPrivacy by mutableStateOf(false)
    private var showActivation by mutableStateOf(false)
    private var showPermission by mutableStateOf(false)
    private var showCustomNotification by mutableStateOf(false)
    private var detailItem by mutableStateOf<ServiceItem?>(null)

    private var listenerAdded = false
    private lateinit var mContentOb: ContentObserver

    private val RL = Shizuku.OnRequestPermissionResultListener { _, _ -> checkShizuku() }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)

        sp = getSharedPreferences("data", 0)

        // 初次使用触发隐私政策
        if (sp.getBoolean("first", true)) {
            showPrivacy = true
            sp.edit().putBoolean("first", false).apply()
        }

        // 注册shizuku授权结果监听器
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && needsWritePermission()) {
            listenerAdded = true
            Shizuku.addRequestPermissionResultListener(RL)
        }

        prefBoot = sp.getBoolean("boot", true)
        prefToast = sp.getBoolean("toast", true)
        prefHide = sp.getBoolean("hide", true)

        // 注册设置项改变的监听器，用于实时更新APP内显示的各个无障碍服务的状态
        mContentOb = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                refreshEnabledFromSettings()
            }
        }
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, mContentOb)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED), false, mContentOb)

        // 读取用户设置“是否隐藏后台”，并进行隐藏后台
        updateExcludeFromRecents()

        // 读取本机无障碍服务、保活列表、置顶列表与当前开启列表
        loadInitialState()

        // 如果设备一次都没打开过无障碍设置界面，则下面这个设置项值不存在，同时本APP是无法获取到无障碍设置列表的。所以要在这里加个判断，如果从来没开启过，则需要本APP来给这个设置项写入1来开启。
        if (Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 0) {
            try {
                Settings.Secure.putInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            } catch (ignored: Exception) {
                showActivation = true
            }
        }

        if (!showActivation) {
            for (item in services) {
                if (daemonSet.contains(item.component)) {
                    startForeGroundDaemon()
                    break
                }
            }
        }

        setContent {
            EgTheme {
                MainScreen()
            }
        }
    }

    private fun loadInitialState() {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val list = am.getInstalledAccessibilityServiceList() ?: emptyList()
        val pm = packageManager
        services = list.map { info ->
            val resolveInfo = info.resolveInfo
            val cn = ComponentName(resolveInfo.serviceInfo.packageName, resolveInfo.serviceInfo.name)
            var icon: Drawable? = null
            var appLabel: String? = null
            var serviceLabel: String? = null
            var desc: String? = null
            try {
                icon = pm.getApplicationIcon(resolveInfo.serviceInfo.packageName)
                appLabel = pm.getApplicationLabel(pm.getApplicationInfo(resolveInfo.serviceInfo.packageName, PackageManager.GET_META_DATA)).toString()
                serviceLabel = pm.getServiceInfo(cn, PackageManager.MATCH_DEFAULT_ONLY).loadLabel(pm).toString()
                desc = info.loadDescription(pm)
            } catch (ignored: PackageManager.NameNotFoundException) {
            }
            if (serviceLabel == null) serviceLabel = appLabel
            val title = when {
                appLabel == null -> "未知应用"
                appLabel == serviceLabel -> serviceLabel ?: appLabel
                else -> "$appLabel/$serviceLabel"
            }
            ServiceItem(
                info = info,
                component = cn,
                icon = icon,
                appLabel = appLabel,
                serviceLabel = serviceLabel,
                title = title,
                description = if (desc.isNullOrEmpty()) "该服务没有描述" else desc,
            )
        }
        daemonSet = getServicesSetFromString(sp.getString("daemon", null))
        topList = getComponentList(sp.getString("top", null))
        enabledSet = getEnabledServicesFromSettings()
    }

    private fun getEnabledServicesFromSettings(): Set<ComponentName> {
        return getServicesSetFromString(Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES))
    }

    private fun getServicesSetFromString(s: String?): Set<ComponentName> {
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

    private fun getComponentList(s: String?): List<ComponentName> {
        val list = mutableListOf<ComponentName>()
        if (s == null || s.isEmpty()) return list
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(s)
        while (splitter.hasNext()) {
            val cn = ComponentName.unflattenFromString(splitter.next())
            if (cn != null) list.add(cn)
        }
        return list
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

    private fun refreshEnabledFromSettings() {
        val enabled = getEnabledServicesFromSettings()
        if (enabledSet == enabled) return
        enabledSet = enabled
    }

    private fun updateExcludeFromRecents() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val tasks = am.appTasks
            if (tasks.isNotEmpty()) {
                tasks[0].setExcludeFromRecents(prefHide)
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // 查看APP是否可以写入安全设置（返回 true 表示还没有拿到 WRITE_SECURE_SETTINGS 权限）
    private fun needsWritePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED
        }
        val packageInfo: PackageInfo = try {
            packageManager.getPackageInfo(packageName, PackageManager.GET_CONFIGURATIONS)
        } catch (ignored: PackageManager.NameNotFoundException) {
            PackageInfo()
        }
        return ((packageInfo.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) == 0
    }

    // 启动前台服务，进行保活!
    private fun startForeGroundDaemon() {
        if (needsWritePermission()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.areNotificationsEnabled()) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
                toast("请授予通知权限")
                return
            }
        }
        // 申请取消电池优化
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(Intent(this, daemonService::class.java))
        } else {
            startService(Intent(this, daemonService::class.java))
        }
    }

    // 检查Shizuku权限，申请Shizuku权限的函数
    private fun checkShizuku() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        if (checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) return
        var b = true
        var c = false
        try {
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(0)
            } else {
                c = true
            }
        } catch (e: Exception) {
            if (checkSelfPermission("moe.shizuku.manager.permission.API_V23") == PackageManager.PERMISSION_GRANTED) {
                c = true
            }
            if (e.javaClass == IllegalStateException::class.java) {
                b = false
                toast("shizuku未运行")
            }
        }
        if (b && c) {
            try {
                // Shizuku 13.x 将 newProcess 标为 private，反射调用与 v12 相同的入口
                val m = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                m.isAccessible = true
                val p = m.invoke(null, arrayOf("sh"), null, null) as ShizukuRemoteProcess
                val out = p.outputStream
                out.write(("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS\nexit\n").toByteArray())
                out.flush()
                out.close()
                p.waitFor()
                if (p.exitValue() == 0) {
                    toast("成功激活")
                }
            } catch (e: Exception) {
                toast("激活失败")
            }
        }
    }

    private fun runRootGrant() {
        try {
            val p = Runtime.getRuntime().exec("su")
            val o = DataOutputStream(p.outputStream)
            o.writeBytes("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS\nexit\n")
            o.flush()
            o.close()
            p.waitFor()
            if (p.exitValue() == 0) {
                toast("成功激活")
            }
        } catch (ignored: Exception) {
            toast("激活失败")
        }
    }

    private fun copyCommand(prefix: String) {
        val cmd = "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("c", prefix + cmd))
        toast("命令已复制到剪切板")
    }

    private fun setServiceEnabled(cn: ComponentName, checked: Boolean) {
        val newSet = enabledSet.toMutableSet()
        if (checked) newSet.add(cn) else newSet.remove(cn)
        enabledSet = newSet
        Settings.Secure.putString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, joinComponentNames(newSet))
    }

    private fun toggleDaemon(cn: ComponentName) {
        val newSet = daemonSet.toMutableSet()
        if (newSet.contains(cn)) newSet.remove(cn) else newSet.add(cn)
        daemonSet = newSet
        sp.edit().putString("daemon", joinComponentNames(newSet)).apply()
        startForeGroundDaemon()
    }

    private fun togglePin(item: ServiceItem) {
        val cn = item.component
        val list = topList.toMutableList()
        val label = item.serviceLabel ?: item.appLabel ?: ""
        if (list.contains(cn)) {
            list.remove(cn)
            toast("已将${label}取消置顶")
        } else {
            list.add(cn)
            toast("已将${label}置顶")
        }
        topList = list
        sp.edit().putString("top", joinComponentNames(list)).apply()
    }

    private fun sortedServices(): List<ServiceItem> {
        val top = topList
        return services.sortedWith(Comparator { a, b ->
            val i1 = top.indexOf(a.component)
            val i2 = top.indexOf(b.component)
            when {
                i2 >= 0 && i1 >= 0 -> if (i1 > i2) -1 else 1
                i2 >= 0 -> 1
                i1 >= 0 -> -1
                else -> 0
            }
        })
    }

    @Composable
    private fun MainScreen() {
        val scrollBehavior = MiuixScrollBehavior()
        val listState = rememberLazyListState()
        val sorted = sortedServices()

        Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = "无障碍管理",
                        scrollBehavior = scrollBehavior,
                        actions = {
                            IconButton(onClick = { showSettings = true }) {
                                Text(
                                    text = "⋮",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                },
            ) { innerPadding ->
                if (sorted.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                        Text(
                            text = "没有找到无障碍服务",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = innerPadding.calculateTopPadding() + 8.dp,
                            bottom = innerPadding.calculateBottomPadding() + 24.dp,
                            start = 12.dp,
                            end = 12.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(sorted, key = { it.component.flattenToString() }) { item ->
                            ServiceCard(item)
                        }
                    }
                }
                // 对话框必须放在 Scaffold content 内：OverlayDialog 依赖 Scaffold 提供的 LocalDialogStates 宿主
                if (showSettings) SettingsDialog()
                if (showCustomNotification) CustomNotificationDialog()
                if (showPermission) PermissionDialog()
                if (showPrivacy) PrivacyDialog()
                if (showActivation) ActivationDialog()
                detailItem?.let { item -> DetailDialog(item) }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ServiceCard(item: ServiceItem) {
        val colors = MiuixTheme.colorScheme
        val pinned = topList.contains(item.component)
        val enabled = enabledSet.contains(item.component)
        val daemon = daemonSet.contains(item.component)
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            colors = CardDefaults.defaultColors(color = colors.surfaceContainer),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { detailItem = item },
                        onLongClick = { togglePin(item) },
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val bitmap = remember(item.component) { item.icon?.let { drawableToImageBitmap(it) } }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(colors.surfaceContainerHigh, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.title,
                            style = MiuixTheme.textStyles.headline1,
                            color = colors.onSurfaceContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (pinned) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "置顶",
                                style = MiuixTheme.textStyles.body2,
                                color = colors.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.description,
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (enabled) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            if (needsWritePermission()) {
                                showPermission = true
                            } else {
                                toggleDaemon(item.component)
                            }
                        },
                    ) {
                        Image(
                            painter = painterResource(if (daemon) R.drawable.lock1 else R.drawable.lock),
                            contentDescription = if (daemon) "取消保活" else "保活",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        if (needsWritePermission()) {
                            showPermission = true
                        } else {
                            setServiceEnabled(item.component, checked)
                        }
                    },
                )
            }
        }
    }

    @Composable
    private fun SettingsDialog() {
        OverlayDialog(
            show = true,
            title = "设置",
            onDismissRequest = { showSettings = false },
        ) {
            Column(Modifier.fillMaxWidth()) {
                SettingSwitchRow("开机启动保活服务", prefBoot) { checked ->
                    prefBoot = checked
                    sp.edit().putBoolean("boot", checked).apply()
                }
                SettingSwitchRow("显示Toast保活提示", prefToast) { checked ->
                    prefToast = checked
                    sp.edit().putBoolean("toast", checked).apply()
                }
                SettingSwitchRow("不显示后台", prefHide) { checked ->
                    prefHide = checked
                    sp.edit().putBoolean("hide", checked).apply()
                    updateExcludeFromRecents()
                }
                BasicComponent(
                    title = "自定义通知文字",
                    summary = "自定义保活通知的标题和内容",
                    onClick = {
                        showSettings = false
                        showCustomNotification = true
                    },
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "关闭",
                    onClick = { showSettings = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun SettingSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        BasicComponent(
            title = title,
            onClick = { onChange(!checked) },
            role = Role.Switch,
            endActions = {
                Switch(
                    checked = checked,
                    onCheckedChange = { onChange(it) },
                )
            },
        )
    }

    @Composable
    private fun CustomNotificationDialog() {
        val titleState = rememberTextFieldState(sp.getString("title", null) ?: "")
        val contentState = rememberTextFieldState(sp.getString("content", null) ?: "")
        OverlayDialog(
            show = true,
            title = "自定义通知文字",
            onDismissRequest = { showCustomNotification = false },
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    state = titleState,
                    label = "通知标题",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    state = contentState,
                    label = "通知内容",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "返回",
                        onClick = { showCustomNotification = false },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "保存",
                        onClick = {
                            val title = titleState.text.toString()
                            val content = contentState.text.toString()
                            if (title.isNotEmpty()) sp.edit().putString("title", title).apply()
                            if (content.isNotEmpty()) sp.edit().putString("content", content).apply()
                            toast("重启保活服务即可生效")
                            showCustomNotification = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    @Composable
    private fun PermissionDialog() {
        val cmd = "pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        OverlayDialog(
            show = true,
            title = "需要安全设置写入权限",
            summary = "安卓5.1和更低版本的设备，需将本APP转换为系统应用。\n\n安卓6.0及更高版本的设备，在下面三个方法中任选一个均可：\n1.连接电脑USB调试后在电脑CMD执行以下命令：\nadb shell $cmd\n\n2.root激活。\n\n3.Shizuku激活。",
            onDismissRequest = { showPermission = false },
        ) {
            Column(Modifier.fillMaxWidth()) {
                TextButton(
                    text = "复制命令",
                    onClick = { copyCommand("adb shell ") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "root激活",
                    onClick = { runRootGrant() },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "Shizuku激活",
                    onClick = { checkShizuku() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "关闭",
                    onClick = { showPermission = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun PrivacyDialog() {
        OverlayDialog(
            show = true,
            title = "隐私政策",
            summary = "本应用不会收集或记录您的任何信息，也不包含任何联网功能。继续使用则代表您同意上述隐私政策。",
            onDismissRequest = { showPrivacy = false },
        ) {
            TextButton(
                text = "OK",
                onClick = { showPrivacy = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    @Composable
    private fun ActivationDialog() {
        OverlayDialog(
            show = true,
            summary = "您的设备尚未启用无障碍服务功能。您可以选择在系统设置-无障碍-打开或关闭任意服务项来激活系统的无障碍服务功能，也可以授权本APP安全设置写入权限以解决。",
            onDismissRequest = { showActivation = false },
        ) {
            Column(Modifier.fillMaxWidth()) {
                TextButton(
                    text = "root激活",
                    onClick = { runRootGrant() },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "复制命令",
                    onClick = { copyCommand("adb shell ") },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "Shizuku激活",
                    onClick = { checkShizuku() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "关闭",
                    onClick = { showActivation = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun DetailDialog(item: ServiceItem) {
        val scrollState = rememberScrollState()
        OverlayDialog(
            show = true,
            title = "服务详细信息",
            onDismissRequest = { detailItem = null },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    text = buildDetailText(item),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(scrollState),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val settingsActivity = item.info.settingsActivityName
                    if (!settingsActivity.isNullOrEmpty()) {
                        TextButton(
                            text = "设置",
                            onClick = {
                                try {
                                    startActivity(Intent().setComponent(ComponentName(item.component.packageName, settingsActivity)))
                                } catch (ignored: Exception) {
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        text = "知道了",
                        onClick = { detailItem = null },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        if (listenerAdded) Shizuku.removeRequestPermissionResultListener(RL)
        if (::mContentOb.isInitialized) contentResolver.unregisterContentObserver(mContentOb)
        super.onDestroy()
    }
}

private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) return drawable.bitmap.asImageBitmap()
    val width = drawable.intrinsicWidth.coerceAtLeast(1)
    val height = drawable.intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, width, height)
    drawable.draw(canvas)
    return bitmap.asImageBitmap()
}

private fun buildDetailText(item: ServiceItem): String {
    val info = item.info
    val fb = info.feedbackType
    val feedback = StringBuilder()
    if ((fb and 32) != 0) feedback.append("盲文反馈\n")
    if ((fb and 16) != 0) feedback.append("通用反馈\n")
    if ((fb and 8) != 0) feedback.append("视觉反馈\n")
    if ((fb and 4) != 0) feedback.append("可听（未说出）反馈\n")
    if ((fb and 2) != 0) feedback.append("触觉反馈\n")
    if ((fb and 1) != 0) feedback.append("口头反馈\n")
    val feedbackText = if (feedback.isEmpty()) "无\n" else feedback.toString()

    val cap = info.capabilities
    val capa = StringBuilder()
    if ((cap and 32) != 0) capa.append("执行手势\n")
    if ((cap and 16) != 0) capa.append("控制显示器放大率\n")
    if ((cap and 8) != 0) capa.append("监听和拦截按键事件\n")
    if ((cap and 4) != 0) capa.append("请求增强的Web辅助功能增强功能。例如，安装脚本以使网页内容更易于访问\n")
    if ((cap and 2) != 0) capa.append("请求触摸探索模式，使触屏操作变成鼠标操作\n")
    if ((cap and 1) != 0) capa.append("读取屏幕内容\n")
    val capaText = if (capa.isEmpty()) "无\n" else capa.toString()

    val eve = info.eventTypes
    val event = StringBuilder()
    if ((eve and 33554432) != 0) event.append("当前正在阅读用户屏幕上下文的助理事件\n")
    if ((eve and 16777216) != 0) event.append("点击控件上下文的事件\n")
    if ((eve and 8388608) != 0) event.append("窗口更改的事件\n")
    if ((eve and 4194304) != 0) event.append("用户结束触摸屏幕的事件\n")
    if ((eve and 2097152) != 0) event.append("用户开始触摸屏幕的事件\n")
    if ((eve and 1048576) != 0) event.append("结束手势检测的事件\n")
    if ((eve and 524288) != 0) event.append("开始手势检测事件\n")
    if ((eve and 262144) != 0) event.append("遍历视图文本事件\n")
    if ((eve and 131072) != 0) event.append("清除可访问性焦点事件\n")
    if ((eve and 65536) != 0) event.append("获得可访问性焦点的事件\n")
    if ((eve and 32768) != 0) event.append("发布公告的应用程序的事件\n")
    if ((eve and 16384) != 0) event.append("更改选中文本的事件\n")
    if ((eve and 8192) != 0) event.append("滚动视图的事件\n")
    if ((eve and 4096) != 0) event.append("窗口内容更改的事件\n")
    if ((eve and 2048) != 0) event.append("结束触摸探索手势的事件\n")
    if ((eve and 1024) != 0) event.append("开始触摸探索手势的事件\n")
    if ((eve and 512) != 0) event.append("控件结束文字输入事件\n")
    if ((eve and 256) != 0) event.append("控件接受文字输入事件\n")
    if ((eve and 128) != 0) event.append("通知状态改变的事件\n")
    if ((eve and 64) != 0) event.append("窗口状态更改的事件\n")
    if ((eve and 32) != 0) event.append("文本框的文字改变事件\n")
    if ((eve and 16) != 0) event.append("控件获得焦点的事件\n")
    if ((eve and 8) != 0) event.append("控件被选取的事件\n")
    if ((eve and 4) != 0) event.append("长按控件的事件\n")
    if ((eve and 2) != 0) event.append("点击控件的事件\n")
    val eventText = if (event.isEmpty()) "无\n" else event.toString()

    val range = if (info.packageNames == null) "全局生效" else info.packageNames.joinToString("\n")

    val fg = info.flags
    val flag = StringBuilder()
    if ((fg and 64) != 0) flag.append("访问所有交互式窗口的内容\n")
    if ((fg and 32) != 0) flag.append("监听和拦截按键事件\n")
    if ((fg and 16) != 0) flag.append("获取屏幕视图上所有控件的ID\n")
    if ((fg and 8) != 0) flag.append("启用Web可访问性增强扩展\n")
    if ((fg and 4) != 0) flag.append("要求系统进入触摸探索模式\n")
    if ((fg and 2) != 0) flag.append("查询窗口中的不重要内容\n")
    if ((fg and 1) != 0) flag.append("默认\n")
    val flagText = if (flag.isEmpty()) "无\n" else flag.toString()

    return "服务类名：\n${item.component.flattenToString()}\n\n特殊能力：\n$capaText\n生效范围：\n$range\n\n反馈方式：\n${feedbackText}捕获事件类型：\n${eventText}特殊标志：\n$flagText"
}