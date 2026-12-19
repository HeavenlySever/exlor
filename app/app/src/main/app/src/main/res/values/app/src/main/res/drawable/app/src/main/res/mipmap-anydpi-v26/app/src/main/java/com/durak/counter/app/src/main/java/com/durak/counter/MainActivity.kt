package com.durak.counter

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Exlor — игровой лаунчер: запускает выбранную игру и сразу показывает кружок со счётчиком. */
class MainActivity : Activity() {

    private val prefs by lazy { getSharedPreferences("exlor", Context.MODE_PRIVATE) }
    private lateinit var content: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun games(): MutableList<String> =
        (prefs.getString("games", "") ?: "").split("|").filter { it.isNotBlank() }.toMutableList()

    private fun saveGames(list: List<String>) {
        prefs.edit().putString("games", list.joinToString("|")).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF14141A.toInt()
        window.navigationBarColor = 0xFF14141A.toInt()

        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF14141A.toInt()) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(24))
        }
        scroll.addView(content)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun pill(t: String, color: Int, onClick: () -> Unit) = TextView(this).apply {
        text = t
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(color); cornerRadius = dp(12).toFloat() }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
        setOnClickListener { onClick() }
    }

    private fun render() {
        content.removeAllViews()

        content.addView(text("Exlor", 34f, Color.WHITE, true))
        content.addView(text("Tg:@Bllessedov", 14f, 0xFF60A5FA.toInt()))
        content.addView(text("\nМои игры", 16f, Color.LTGRAY, true))

        val list = games()
        if (list.isEmpty()) {
            content.addView(
                text(
                    "Пока пусто. Нажмите «Добавить игру» и выберите Дурак Онлайн. " +
                        "Потом тапните по иконке: игра запустится, а поверх неё появится кружок счётчика.",
                    13f, Color.GRAY
                ).apply { setPadding(0, dp(8), 0, dp(8)) }
            )
        } else {
            list.chunked(4).forEach { chunk ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(12), 0, 0)
                }
                chunk.forEach { pkg -> row.addView(gameTile(pkg)) }
                repeat(4 - chunk.size) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                }
                content.addView(row)
            }
            content.addView(text("Долгий тап по иконке — убрать из лаунчера", 11f, Color.GRAY).apply {
                setPadding(0, dp(12), 0, 0)
            })
        }

        content.addView(pill("＋  Добавить игру", 0xFF3B82F6.toInt()) { pickApp() })
        content.addView(pill("Остановить счётчик", 0xFF3A3A44.toInt()) {
            stopService(Intent(this, OverlayService::class.java))
            Toast.makeText(this, "Счётчик остановлен", Toast.LENGTH_SHORT).show()
        })
    }

    private fun gameTile(pkg: String): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pm = packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60))
            info?.let { setImageDrawable(pm.getApplicationIcon(it)) }
        }
        val label = text(info?.let { pm.getApplicationLabel(it).toString() } ?: pkg, 12f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(dp(2), dp(4), dp(2), 0)
        }
        tile.addView(icon)
        tile.addView(label)
        tile.setOnClickListener { launchGame(pkg) }
        tile.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setMessage("Убрать из лаунчера?")
                .setPositiveButton("Убрать") { _, _ ->
                    saveGames(games().also { it.remove(pkg) }); render()
                }
                .setNegativeButton("Отмена", null)
                .show()
            true
        }
        return tile
    }

    private fun pickApp() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val pm = packageManager
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedWith(
                compareByDescending<Pair<String, String>> {
                    val n = it.second.lowercase()
                    n.contains("дурак") || n.contains("durak")
                }.thenBy { it.second.lowercase() }
            )
        if (apps.isEmpty()) {
            Toast.makeText(this, "Приложения не найдены", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Выберите игру")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                val list = games()
                if (apps[i].first !in list) list.add(apps[i].first)
                saveGames(list)
                render()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun launchGame(pkg: String) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Разрешите «Поверх других окон» для Exlor и тапните по игре снова", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch == null) {
            Toast.makeText(this, "Не удалось запустить игру", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        startActivity(launch)
    }
}
