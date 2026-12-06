package ru.autorus.shizuku.data

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("autorus_settings", Context.MODE_PRIVATE)

    fun selectedPackages(): Set<String> =
        prefs.getStringSet("selected_packages", emptySet())?.toSet() ?: emptySet()

    fun saveSelected(packages: Set<String>) {
        prefs.edit().putStringSet("selected_packages", packages.toSet()).apply()
    }

    fun darkTheme(): Boolean = prefs.getBoolean("dark_theme", true)
    fun setDarkTheme(enabled: Boolean) { prefs.edit().putBoolean("dark_theme", enabled).apply() }
    fun showSystem(): Boolean = prefs.getBoolean("show_system", false)
    fun setShowSystem(enabled: Boolean) { prefs.edit().putBoolean("show_system", enabled).apply() }

    fun addLog(message: String) {
        val old = prefs.getString("operation_log", "").orEmpty()
            .lines().filter { it.isNotBlank() }.takeLast(99)
        prefs.edit().putString("operation_log",
            (old + "${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}  $message")
                .joinToString("\n")).apply()
    }

    fun getLog(): String = prefs.getString("operation_log", "").orEmpty()
}
