package ru.autorus.shizuku

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.rikka.shizuku.Shizuku
import ru.autorus.shizuku.data.AppPrefs
import ru.autorus.shizuku.data.TranslationCache
import ru.autorus.shizuku.translate.TranslationAccessibilityService

class MainActivity : ComponentActivity() {
    private val requestCode = 7102
    private var shizukuGranted by mutableStateOf(false)
    private var shizukuRunning by mutableStateOf(false)

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == requestCode) {
            shizukuGranted = result == PackageManager.PERMISSION_GRANTED
            refreshShizuku()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refreshShizuku()
        setContent {
            AutoRusApp(
                shizukuRunning = shizukuRunning,
                shizukuGranted = shizukuGranted,
                requestShizuku = { requestShizukuPermission() },
                refreshShizuku = { refreshShizuku() }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshShizuku()
    }

    private fun refreshShizuku() {
        shizukuRunning = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        shizukuGranted = shizukuRunning && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    private fun requestShizukuPermission() {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) return
        if (!Shizuku.isPreV11()) Shizuku.requestPermission(requestCode)
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }
}

private data class InstalledApp(
    val label: String,
    val packageName: String,
    val icon: android.graphics.drawable.Drawable,
    val system: Boolean
)

private enum class Page(val title: String) {
    HOME("Главная"), APPS("Приложения"), TOOLS("Shizuku"), LOG("Журнал"), SETTINGS("Настройки")
}

@Composable
private fun AutoRusApp(
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    requestShizuku: () -> Unit,
    refreshShizuku: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var page by remember { mutableStateOf(Page.HOME) }
    var selected by remember { mutableStateOf(prefs.selectedPackages()) }
    var darkTheme by remember { mutableStateOf(prefs.darkTheme()) }
    var showSystem by remember { mutableStateOf(prefs.showSystem()) }
    var query by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf("Готов к работе") }
    var refresh by remember { mutableIntStateOf(0) }

    val accessibilityEnabled = remember(refresh) {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(context.packageName + "/" + TranslationAccessibilityService::class.java.name) == true
    }
    val apps = remember(refresh) { loadApps(context.packageManager) }
    val filteredApps = apps.filter {
        (showSystem || !it.system) &&
            (it.label.contains(query, true) || it.packageName.contains(query, true))
    }
    val cacheCount = remember(refresh) { runCatching { TranslationCache(context).count() }.getOrDefault(0) }

    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("AutoRus", fontWeight = FontWeight.Bold)
                            Text("Переводчик интерфейса", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    actions = {
                        IconButton(onClick = { refresh++; refreshShizuku() }) {
                            Icon(Icons.Default.Bolt, contentDescription = "Обновить статус")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    val destinations = listOf(
                        Page.HOME to Icons.Default.Home,
                        Page.APPS to Icons.Default.Apps,
                        Page.TOOLS to Icons.Default.Shield,
                        Page.LOG to Icons.Default.History,
                        Page.SETTINGS to Icons.Default.Settings
                    )
                    destinations.forEach { (destination, icon) ->
                        NavigationBarItem(
                            selected = page == destination,
                            onClick = { page = destination },
                            icon = { Icon(icon, contentDescription = destination.title) },
                            label = { Text(destination.title, maxLines = 1) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                when (page) {
                    Page.HOME -> HomePage(
                        shizukuRunning, shizukuGranted, accessibilityEnabled,
                        selected.size, cacheCount,
                        onApps = { page = Page.APPS },
                        onTools = { page = Page.TOOLS },
                        onAccessibility = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    )
                    Page.APPS -> AppsPage(
                        apps = filteredApps,
                        query = query,
                        onQuery = { query = it },
                        showSystem = showSystem,
                        onShowSystem = {
                            showSystem = it
                            prefs.setShowSystem(it)
                        },
                        selected = selected,
                        onToggle = {
                            selected = if (it.packageName in selected) selected - it.packageName else selected + it.packageName
                            prefs.saveSelected(selected)
                            statusMessage = if (it.packageName in selected) "Приложение добавлено" else "Приложение исключено"
                        },
                        onRefresh = { refresh++; statusMessage = "Список обновлён" }
                    )
                    Page.TOOLS -> ShizukuPage(
                        shizukuRunning, shizukuGranted, accessibilityEnabled,
                        requestShizuku, refreshShizuku,
                        onAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        packageName = context.packageName
                    )
                    Page.LOG -> LogPage(prefs.getLog(), cacheCount, onClearCache = {
                        TranslationCache(context).clearAll()
                        refresh++
                        statusMessage = "Кэш переводов очищен"
                        prefs.addLog(statusMessage)
                    })
                    Page.SETTINGS -> SettingsPage(
                        darkTheme = darkTheme,
                        onDarkTheme = {
                            darkTheme = it
                            prefs.setDarkTheme(it)
                        },
                        onClearCache = {
                            TranslationCache(context).clearAll()
                            refresh++
                            statusMessage = "Кэш очищен"
                            prefs.addLog(statusMessage)
                        },
                        onAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePage(
    shizukuRunning: Boolean, shizukuGranted: Boolean, accessibilityEnabled: Boolean,
    selectedCount: Int, cacheCount: Int, onApps: () -> Unit, onTools: () -> Unit,
    onAccessibility: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Твой интерфейс. Твой язык.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Переводи текст в выбранных приложениях прямо во время использования.",
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Button(onClick = onApps, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Language, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Выбрать приложения")
                    }
                }
            }
        }
        item { Text("Состояние системы", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusCard("Shizuku", if (!shizukuRunning) "Не запущен" else if (shizukuGranted) "Подключён" else "Нужно разрешение",
                    shizukuGranted, Modifier.weight(1f))
                StatusCard("Accessibility", if (accessibilityEnabled) "Включена" else "Нужна настройка",
                    accessibilityEnabled, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("Выбрано приложений", selectedCount.toString(), Modifier.weight(1f))
                MetricCard("Фраз в кэше", cacheCount.toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Быстрый запуск", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = onTools, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Shield, contentDescription = null)
                        Spacer(Modifier.width(8.dp)); Text("Проверить Shizuku")
                    }
                    OutlinedButton(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Tune, contentDescription = null)
                        Spacer(Modifier.width(8.dp)); Text("Настроить службу перевода")
                    }
                }
            }
        }
        item {
            Text("Подсказка: после включения службы специальных возможностей выбери приложения во вкладке «Приложения».",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatusCard(title: String, value: String, ok: Boolean, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Shield,
                contentDescription = null,
                tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AppsPage(
    apps: List<InstalledApp>, query: String, onQuery: (String) -> Unit,
    showSystem: Boolean, onShowSystem: (Boolean) -> Unit,
    selected: Set<String>, onToggle: (InstalledApp) -> Unit, onRefresh: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query, onValueChange = onQuery, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Название или имя пакета") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true, shape = RoundedCornerShape(16.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Системные приложения", modifier = Modifier.weight(1f))
            Switch(showSystem, onShowSystem)
            TextButton(onClick = onRefresh) { Text("Обновить") }
        }
        Text("Выбрано: ${selected.size}", style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(apps, key = { it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().clickable { onToggle(app) }.padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(app.icon.toBitmap(52, 52).asImageBitmap(), null, Modifier.size(44.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(app.label, fontWeight = FontWeight.SemiBold)
                        Text(app.packageName, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (app.packageName in selected) "Перевод включён" else "Оригинал",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (app.packageName in selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Checkbox(app.packageName in selected, { onToggle(app) })
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ShizukuPage(
    running: Boolean, granted: Boolean, accessibility: Boolean,
    request: () -> Unit, refresh: () -> Unit, onAccessibility: () -> Unit, packageName: String
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Shizuku", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(if (!running) "Служба Shizuku не обнаружена" else if (granted) "Доступ разрешён" else "Shizuku запущен, но разрешение не выдано")
                    Button(onClick = request, enabled = running && !granted, modifier = Modifier.fillMaxWidth()) {
                        Text(if (granted) "Разрешение получено" else "Запросить разрешение")
                    }
                    OutlinedButton(onClick = refresh, modifier = Modifier.fillMaxWidth()) { Text("Проверить подключение") }
                }
            }
        }
        item { InfoRow("Пакет приложения", packageName) }
        item { InfoRow("Служба Accessibility", if (accessibility) "Включена" else "Не включена") }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Как добавить AutoRus в Shizuku", fontWeight = FontWeight.Bold)
                    Text("1. Установи и запусти Shizuku.\n2. Запусти службу Shizuku через Wireless debugging или root.\n3. Вернись сюда и нажми «Запросить разрешение».\n4. Подтверди запрос в Shizuku.")
                    Text("Shizuku показывает настоящее имя и пакет приложения. Выдать AutoRus роль файлового менеджера или подменить его идентичность нельзя — разрешения привязаны к UID приложения.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            OutlinedButton(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) {
                Text("Открыть настройки специальных возможностей")
            }
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun LogPage(log: String, cacheCount: Int, onClearCache: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Журнал операций", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Сохранено переводов: $cacheCount")
        OutlinedButton(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.CleaningServices, contentDescription = null)
            Spacer(Modifier.width(8.dp)); Text("Очистить кэш переводов")
        }
        Card(Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp)) {
            if (log.isBlank()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Пока нет записей", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.padding(12.dp)) {
                    items(log.lines().reversed()) { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 5.dp))
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    darkTheme: Boolean, onDarkTheme: (Boolean) -> Unit,
    onClearCache: () -> Unit, onAccessibility: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Настройки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DarkMode, contentDescription = null)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Тёмная тема", fontWeight = FontWeight.SemiBold)
                        Text("Использовать тёмное оформление", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(darkTheme, onDarkTheme)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Перевод", fontWeight = FontWeight.SemiBold)
                    Text("Язык результата: Русский")
                    Text("Движок: Google ML Kit On-device")
                    Text("Исходный язык: Автоопределение")
                    Text("Модели загружаются при первом использовании и затем работают локально.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            OutlinedButton(onClick = onAccessibility, modifier = Modifier.fillMaxWidth()) {
                Text("Настроить AccessibilityService")
            }
        }
        item {
            OutlinedButton(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
                Text("Очистить локальный кэш")
            }
        }
        item {
            Text("AutoRus Pro · версия 1.1.0\nПеревод выполняется на устройстве. Текст экранных элементов обрабатывается службой специальных возможностей.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun loadApps(pm: PackageManager): List<InstalledApp> =
    pm.getInstalledApplications(PackageManager.GET_META_DATA)
        .filter { it.packageName != "ru.autorus.shizuku" }
        .mapNotNull { info ->
            runCatching {
                InstalledApp(pm.getApplicationLabel(info).toString(), info.packageName,
                    pm.getApplicationIcon(info), (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
