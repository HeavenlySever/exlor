package com.durak.counter

import kotlin.math.max
import kotlin.random.Random

enum class Suit(val symbol: String, val red: Boolean) {
    SPADES("♠", false), CLUBS("♣", false), HEARTS("♥", true), DIAMONDS("♦", true)
}

enum class Place { UNKNOWN, MINE, PLAYED, OPP }

enum class Mode(val title: String) {
    MINE("Мои"), PLAYED("Вышла"), OPP("У соп."), EXCL("Нет у соп."), TRUMP("Козырь")
}

data class Card(val suit: Suit, val rank: Int) {
    val label: String
        get() = when (rank) {
            11 -> "В"; 12 -> "Д"; 13 -> "К"; 14 -> "Т"; else -> rank.toString()
        }
}

class Probs(val card: Map<Card, DoubleArray>, val trumpAny: DoubleArray)

class GameState(val deckSize: Int, opponentsInit: Int) {

    companion object {
        val SIZES = listOf(24, 36, 52)
        fun maxOpponents(size: Int) = when (size) { 24 -> 2; 36 -> 4; else -> 5 }
    }

    private val minRank = when (deckSize) { 24 -> 9; 36 -> 6; else -> 2 }
    val ranks: List<Int> = (minRank..14).toList()
    val cards: List<Card> = Suit.values().flatMap { s -> ranks.map { Card(s, it) } }

    var opponents = opponentsInit.coerceIn(1, maxOpponents(deckSize))
    var selectedOpp = 0
    var trumpCard: Card? = null

    val place = HashMap<Card, Place>().apply { cards.forEach { put(it, Place.UNKNOWN) } }
    val owner = HashMap<Card, Int>()
    val oppHand = IntArray(5) { 6 }
    val excluded = Array(5) { HashSet<Card>() }

    private val rnd = Random(System.nanoTime())

    // ---------- счётчики ----------
    fun known(i: Int) = cards.count { place[it] == Place.OPP && owner[it] == i }
    fun handOf(i: Int) = max(oppHand[i], known(i))
    fun playedCount() = cards.count { place[it] == Place.PLAYED }
    fun mineCount() = cards.count { place[it] == Place.MINE }

    fun deckRemaining(): Int {
        val inHands = (0 until opponents).sumOf { handOf(it) }
        return max(0, deckSize - playedCount() - mineCount() - inHands)
    }

    fun trumpInDeck(): Boolean {
        val t = trumpCard ?: return false
        return place[t] == Place.UNKNOWN && deckRemaining() > 0
    }

    fun trumpUnknown(): Int {
        val t = trumpCard?.suit ?: return 0
        return cards.count { it.suit == t && place[it] == Place.UNKNOWN }
    }

    private fun slots(i: Int) = max(0, handOf(i) - known(i))
    private fun deckSlots() = max(0, deckRemaining() - if (trumpInDeck()) 1 else 0)

    // ---------- действия ----------
    fun adjustHand(i: Int, d: Int) {
        oppHand[i] = max(known(i), handOf(i) + d)
    }

    fun refill() {
        for (i in 0 until opponents) {
            val need = max(0, 6 - handOf(i))
            val give = minOf(need, deckRemaining())
            oppHand[i] = handOf(i) + give
        }
    }

    fun tap(card: Card, mode: Mode) {
        for (i in 0 until opponents) oppHand[i] = handOf(i)
        val old = place[card]!!
        val oldOwner = owner[card]

        when (mode) {
            Mode.TRUMP -> { trumpCard = if (trumpCard == card) null else card; return }
            Mode.EXCL -> {
                if (old == Place.UNKNOWN) {
                    val s = excluded[selectedOpp]
                    if (!s.remove(card)) s.add(card)
                }
                return
            }
            else -> {}
        }

        val new = when (mode) {
            Mode.MINE -> Place.MINE
            Mode.PLAYED -> Place.PLAYED
            else -> Place.OPP
        }

        // повторный тап — отмена
        if (old == new && (new != Place.OPP || oldOwner == selectedOpp)) {
            place[card] = Place.UNKNOWN
            owner.remove(card)
            return
        }

        if (old == Place.OPP && oldOwner != null) {
            oppHand[oldOwner] = max(0, oppHand[oldOwner] - 1)
        }
        if (new == Place.OPP && (old == Place.PLAYED || old == Place.OPP)) {
            oppHand[selectedOpp]++
        }
        if (new == Place.PLAYED && old == Place.UNKNOWN) {
            oppHand[selectedOpp] = max(0, oppHand[selectedOpp] - 1)
        }

        place[card] = new
        if (new == Place.OPP) owner[card] = selectedOpp else owner.remove(card)
        excluded.forEach { it.remove(card) }
    }

    // ---------- вероятности ----------
    fun compute(): Probs {
        val trump = trumpCard?.suit
        val inDeckTrump = trumpInDeck()
        val pool = cards.filter { place[it] == Place.UNKNOWN && !(inDeckTrump && it == trumpCard) }
        val sl = IntArray(opponents) { slots(it) }
        val tot = sl.sum() + deckSlots()
        val map = HashMap<Card, DoubleArray>()
        val any = DoubleArray(opponents)
        if (tot == 0 || pool.isEmpty()) {
            pool.forEach { map[it] = DoubleArray(opponents) }
            return Probs(map, any)
        }
        val knownTrump = IntArray(opponents) { i ->
            cards.count { place[it] == Place.OPP && owner[it] == i && it.suit == trump }
        }
        val hasExcl = (0 until opponents).any { excluded[it].isNotEmpty() }

        if (!hasExcl) {
            pool.forEach { c -> map[c] = DoubleArray(opponents) { sl[it].toDouble() / tot } }
            val u = pool.count { it.suit == trump }
            for (i in 0 until opponents) {
                if (knownTrump[i] > 0) { any[i] = 1.0; continue }
                var p = 1.0
                for (k in 0 until sl[i]) {
                    p *= max(0.0, (tot - u - k).toDouble()) / (tot - k).toDouble()
                }
                any[i] = 1.0 - p
            }
        } else {
            val n = 2000
            val counts = HashMap<Card, IntArray>()
            pool.forEach { counts[it] = IntArray(opponents) }
            val anyCnt = IntArray(opponents)
            repeat(n) {
                val sh = pool.shuffled(rnd).toMutableList()
                val order = (0 until opponents).shuffled(rnd)
                for (i in order) {
                    var need = sl[i]
                    var gotTrump = knownTrump[i] > 0
                    val itr = sh.iterator()
                    while (need > 0 && itr.hasNext()) {
                        val c = itr.next()
                        if (c in excluded[i]) continue
                        itr.remove()
                        counts[c]!![i]++
                        need--
                        if (c.suit == trump) gotTrump = true
                    }
                    if (gotTrump) anyCnt[i]++
                }
            }
            pool.forEach { c -> map[c] = DoubleArray(opponents) { counts[c]!![it].toDouble() / n } }
            for (i in 0 until opponents) any[i] = anyCnt[i].toDouble() / n
        }
        return Probs(map, any)
    }
}
