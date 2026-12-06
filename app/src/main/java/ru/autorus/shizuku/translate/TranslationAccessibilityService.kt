package ru.autorus.shizuku.translate

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import ru.autorus.shizuku.data.AppPrefs
import ru.autorus.shizuku.data.TranslationCache
import java.util.concurrent.ConcurrentHashMap

class TranslationAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var cache: TranslationCache
    private lateinit var prefs: AppPrefs
    private lateinit var windowManager: WindowManager
    private val overlays = mutableListOf<View>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val languageIdentifier by lazy { LanguageIdentification.getClient() }
    private val translator by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN)
                .build()
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        cache = TranslationCache(this)
        prefs = AppPrefs(this)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs.addLog("Служба перевода запущена")
        translator.downloadModelIfNeeded()
            .addOnSuccessListener { prefs.addLog("Модель EN → RU готова") }
            .addOnFailureListener { prefs.addLog("Не удалось загрузить модель перевода: ${it.message}") }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::prefs.isInitialized) return
        val allowed = prefs.selectedPackages()
        if (event.packageName?.toString() !in allowed) {
            clearOverlays()
            return
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            clearOverlays()
            rootInActiveWindow?.let { root -> processTree(root, 0) }
        }, 300)
    }

    private fun processTree(node: AccessibilityNodeInfo, depth: Int) {
        if (depth > 35 || overlays.size >= 45) return
        val text = node.text?.toString()?.trim().orEmpty()
        if (isTranslatable(text)) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) translateAndOverlay(text, bounds)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            processTree(child, depth + 1)
            child.recycle()
        }
    }

    private fun isTranslatable(value: String): Boolean {
        if (value.length !in 2..180 || value.isBlank()) return false
        if (value.none { it.isLetter() }) return false
        if (value.contains("%s") || value.contains("%d") || value.contains("%1$") || value.contains("\\n")) return false
        if (value.startsWith("http", true) || value.contains("://")) return false
        if (value.matches(Regex("[A-Za-z0-9_:.\\-/]+")) && (value.contains("_") || value.contains(".") || value.contains("/") || value.contains(":") || value.length > 32)) return false
        return true
    }

    private fun translateAndOverlay(source: String, bounds: Rect) {
        cache.get(source)?.let { showOverlay(it, bounds); return }
        if (!inFlight.add(source)) return
        languageIdentifier.identifyLanguage(source)
            .addOnSuccessListener { language ->
                val from = if (language == "en") TranslateLanguage.ENGLISH else {
                    if (language == "und") null else TranslateLanguage.fromLanguageTag(language)
                }
                if (from == null || from == TranslateLanguage.RUSSIAN) {
                    inFlight.remove(source)
                    return@addOnSuccessListener
                }
                val activeTranslator = if (from == TranslateLanguage.ENGLISH) translator else
                    Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(TranslateLanguage.RUSSIAN).build())
                activeTranslator.downloadModelIfNeeded()
                    .addOnSuccessListener {
                        activeTranslator.translate(source)
                            .addOnSuccessListener { translated ->
                                cache.put(source, translated)
                                showOverlay(translated, bounds)
                                inFlight.remove(source)
                                if (activeTranslator !== translator) activeTranslator.close()
                            }
                            .addOnFailureListener {
                                prefs.addLog("Ошибка перевода: ${it.message}")
                                inFlight.remove(source)
                                if (activeTranslator !== translator) activeTranslator.close()
                            }
                    }
                    .addOnFailureListener {
                        prefs.addLog("Ошибка загрузки языковой модели: ${it.message}")
                        inFlight.remove(source)
                        if (activeTranslator !== translator) activeTranslator.close()
                    }
            }
            .addOnFailureListener { inFlight.remove(source) }
    }

    private fun showOverlay(translated: String, bounds: Rect) {
        if (translated.isBlank()) return
        handler.post {
            if (overlays.size >= 45) return@post
            val view = TextView(this).apply {
                text = translated
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding(5, 2, 5, 2)
                setBackgroundColor(0xE6262933.toInt())
                maxLines = 5
                gravity = Gravity.CENTER_VERTICAL
            }
            val params = WindowManager.LayoutParams(
                bounds.width().coerceAtLeast(48),
                bounds.height().coerceAtLeast(24),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                x = bounds.left
                y = bounds.top
            }
            runCatching {
                windowManager.addView(view, params)
                overlays.add(view)
            }.onFailure { prefs.addLog("Не удалось показать перевод: ${it.message}") }
        }
    }

    private fun clearOverlays() {
        overlays.toList().forEach { view -> runCatching { windowManager.removeView(view) } }
        overlays.clear()
    }

    override fun onInterrupt() {
        clearOverlays()
    }

    override fun onDestroy() {
        clearOverlays()
        if (::cache.isInitialized) cache.close()
        if (::prefs.isInitialized) prefs.addLog("Служба перевода остановлена")
        if (runCatching { true }.getOrDefault(false)) {
            runCatching { translator.close() }
            runCatching { languageIdentifier.close() }
        }
        super.onDestroy()
    }
}
