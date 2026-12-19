package com.durak.counter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private lateinit var panelLp: WindowManager.LayoutParams

    private var state = GameState(36, 1)
    private var mode = Mode.PLAYED

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        createBubble()
        createPanel()
        collapse()
    }

    override fun onDestroy() {
        bubble?.let { runCatching { wm.removeView(it) } }
        panel?.let { runCatching { wm.removeView(it) } }
        super.onDestroy()
    }

    private fun startAsForeground() {
        val channelId = "durak_counter"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Счётчик карт", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, channelId)
            .setContentTitle("Exlor: счётчик работает")
            .setContentText("Tg:@Bllessedov")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // ---------- helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, r: Int = 6) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    private fun overlayParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun tv(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun btn(text: String, selected: Boolean = false, weight: Float = 0f, onClick: () -> Unit) =
        TextView(this).apply {
            this.text = text
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(Color.WHITE)
            background = bg(if (selected) 0xFF3B82F6.toInt() else 0xFF3A3A44.toInt())
            setPadding(dp(6), dp(7), dp(6), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                if (weight > 0f) 0 else LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                weight
            ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            setOnClickListener { onClick() }
        }

    private fun makeDraggable(
        handle: View,
        lp: WindowManager.LayoutParams,
        target: () -> View?,
        onClick: (() -> Unit)? = null
    ) {
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt()
                    val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) moved = true
                    if (moved) {
                        lp.x = sx + dx; lp.y = sy + dy
                        target()?.let { runCatching { wm.updateViewLayout(it, lp) } }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onClick?.invoke()
                    true
                }
                else -> false
            }
        }
    }

    // ---------- bubble / panel ----------
    private fun createBubble() {
        bubbleLp = overlayParams(dp(48), dp(48)).apply { x = dp(8); y = dp(160) }
        bubble = TextView(this).apply {
            text = "🂡"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xDD3B82F6.toInt())
            }
        }
        makeDraggable(bubble!!, bubbleLp, { bubble }) { expand() }
    }

    private fun createPanel() {
        val w = (resources.displayMetrics.widthPixels * 0.97f).toInt()
        panelLp = overlayParams(w, WindowManager.LayoutParams.WRAP_CONTENT).apply {
            x = (resources.displayMetrics.widthPixels - w) / 2
            y = dp(80)
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(0xF01E1E24.toInt(), 10)
            setPadding(dp(6), dp(4), dp(6), dp(6))
        }
    }

    private var bubbleShown = false
    private var panelShown = false

    private fun collapse() {
        if (panelShown) { wm.removeView(panel); panelShown = false }
        if (!bubbleShown) { wm.addView(bubble, bubbleLp); bubbleShown = true }
    }

    private fun expand() {
        if (bubbleShown) { wm.removeView(bubble); bubbleShown = false }
        if (!panelShown) { wm.addView(panel, panelLp); panelShown = true }
        refresh()
    }

    private fun newGame() {
        state = GameState(state.deckSize, state.opponents)
        refresh()
    }

    private fun cycleDeck() {
        val sizes = GameState.SIZES
        val next = sizes[(sizes.indexOf(state.deckSize) + 1) % sizes.size]
        state = GameState(next, state.opponents)
        refresh()
    }

    private fun cycleOpp() {
        val max = GameState.maxOpponents(state.deckSize)
        state.opponents = state.opponents % max + 1
        if (state.selectedOpp >= state.opponents) state.selectedOpp = 0
        refresh()
    }

    private fun pct(p: Double) = "${(p * 100).roundToInt()}%"

    private fun modeHint() = when (mode) {
        Mode.MINE -> "Тап по карте: она у меня (повторный тап — отмена)"
        Mode.PLAYED -> "Тап: карта вышла / бито (неизвестная — минус карта у выбранного соп.)"
        Mode.OPP -> "Тап: карта точно у выбранного соперника (например, он её взял)"
        Mode.EXCL -> "Тап: этой карты НЕТ у выбранного соперника (он не побил / не подкинул)"
        Mode.TRUMP -> "Тап: карта-козырь внизу колоды"
    }

    // ---------- UI ----------
    private fun refresh() {
        val p = panel ?: return
        if (!panelShown) return
        val s = state
        p.removeAllViews()

        // заголовок
        val header = row()
        val title = tv("☰ Exlor", 13f, Color.WHITE, true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        header.addView(title)
        header.addView(btn("Колода ${s.deckSize}") { cycleDeck() })
        header.addView(btn("Соп: ${s.opponents}") { cycleOpp() })
        header.addView(btn("⟳") { newGame() })
        header.addView(btn("—") { collapse() })
        header.addView(btn("✕") { stopSelf() })
        p.addView(header)
        makeDraggable(title, panelLp, { panel })

        // режимы
        val modes = row()
        Mode.values().forEach { m ->
            modes.addView(btn(m.title, m == mode, 1f) { mode = m; refresh() })
        }
        p.addView(modes)

        // соперник и рука
        val r3 = row()
        if (s.opponents > 1) {
            r3.addView(tv("Соп.", 12f, Color.LTGRAY))
            for (i in 0 until s.opponents) {
                r3.addView(btn("${i + 1}", i == s.selectedOpp) { s.selectedOpp = i; refresh() })
            }
        }
        r3.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        r3.addView(btn("−") { s.adjustHand(s.selectedOpp, -1); refresh() })
        r3.addView(tv(" рука ${s.handOf(s.selectedOpp)} ", 12f))
        r3.addView(btn("+") { s.adjustHand(s.selectedOpp, +1); refresh() })
        r3.addView(btn("Добор") { s.refill(); refresh() })
        p.addView(r3)

        // инфо
        val probs = s.compute()
        val sel = s.selectedOpp
        val sb = StringBuilder()
        sb.append("Колода: ${s.deckRemaining()}")
        s.trumpCard?.let {
            sb.append("  •  Козырь ${it.suit.symbol}: неизвестно ${s.trumpUnknown()} из ${s.ranks.size}")
        }
        sb.append("\n")
        for (i in 0 until s.opponents) {
            val list = s.cards.filter { s.place[it] == Place.OPP && s.owner[it] == i }
                .joinToString(" ") { "${it.label}${it.suit.symbol}" }
            sb.append("Соп.${i + 1}: ${s.handOf(i)} карт, известно: ${list.ifEmpty { "—" }}\n")
        }
        if (s.trumpCard != null) {
            sb.append("Шанс козыря у соп.${sel + 1}: ${pct(probs.trumpAny[sel])}\n")
        }
        sb.append("Мои: ${s.mineCount()}  •  Вышло: ${s.playedCount()}")
        p.addView(tv(sb.toString(), 12f).apply { setPadding(dp(4), dp(4), dp(4), dp(2)) })
        p.addView(tv(modeHint(), 10f, Color.GRAY).apply { setPadding(dp(4), 0, dp(4), dp(4)) })

        // сетка карт
        for (suit in Suit.values()) {
            val r = row()
            for (rank in s.ranks) {
                r.addView(cell(Card(suit, rank), probs))
            }
            p.addView(r)
        }
        p.addView(tv("Exlor  •  Tg:@Bllessedov", 10f, Color.GRAY).apply {
            gravity = Gravity.END
            setPadding(dp(4), dp(4), dp(4), 0)
        })
    }

    private fun cell(card: Card, probs: Probs): TextView {
        val s = state
        val pl = s.place[card]!!
        val isTrumpCard = s.trumpCard == card
        val sub = when (pl) {
            Place.UNKNOWN -> when {
                isTrumpCard && s.trumpInDeck() -> "низ"
                card in s.excluded[s.selectedOpp] -> "✗"
                else -> pct(probs.card[card]?.getOrNull(s.selectedOpp) ?: 0.0)
            }
            Place.MINE -> "я"
            Place.PLAYED -> "×"
            Place.OPP -> if (s.opponents > 1) "С${(s.owner[card] ?: 0) + 1}" else "соп"
        }
        val bgColor = when {
            pl == Place.MINE -> 0xFFBFDBFE.toInt()
            pl == Place.PLAYED -> 0xFF4A4A52.toInt()
            pl == Place.OPP -> 0xFFFDE68A.toInt()
            isTrumpCard -> 0xFFDDD6FE.toInt()
            else -> 0xFFF2F2F2.toInt()
        }
        val textColor = when {
            pl == Place.PLAYED -> 0xFF999999.toInt()
            card.suit.red -> 0xFFD32F2F.toInt()
            else -> 0xFF111111.toInt()
        }
        return TextView(this).apply {
            text = "${card.label}${card.suit.symbol}\n$sub"
            textSize = if (s.ranks.size > 9) 9f else 11f
            gravity = Gravity.CENTER
            setTextColor(textColor)
            background = bg(bgColor, 4)
            setPadding(0, dp(4), 0, dp(4))
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(1), dp(1), dp(1), dp(1))
            }
            setOnClickListener { s.tap(card, mode); refresh() }
        }
    }
}
