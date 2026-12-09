package com.innova.drive.data.places

import java.time.LocalDateTime

/**
 * Minimal parser for the most common OSM `opening_hours` forms. Anything it does not fully understand
 * (public holidays, months, sunrise, comments, `||`, week numbers, ...) yields `null` = unknown, so the UI
 * never claims a place is open or closed on a guess.
 *
 * Supported: `24/7`; rules separated by `;`, each `[days] HH:MM-HH:MM[,HH:MM-HH:MM...]` or `[days] off|closed`;
 * days as `Mo`, `Mo-Fr`, `Mo,We,Fr`, `Fr-Mo` (wrapping); times up to `24:00`; spans past midnight (`22:00-02:00`).
 * Later rules override earlier ones for the days they name (OSM semantics).
 */
object OpeningHours {
    private val DAYS = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    private val DAY_SPEC = Regex("""^(Mo|Tu|We|Th|Fr|Sa|Su)(-(Mo|Tu|We|Th|Fr|Sa|Su))?(,(Mo|Tu|We|Th|Fr|Sa|Su)(-(Mo|Tu|We|Th|Fr|Sa|Su))?)*$""")
    private val SPAN = Regex("""^(\d{1,2}):(\d{2})-(\d{1,2}):(\d{2})$""")

    /** Minutes from 00:00; end may exceed 1440 when the span runs past midnight. */
    internal data class Span(val start: Int, val end: Int)

    /** Parsed weekly schedule, index 0 = Monday. Null when the string is not fully understood. */
    class Schedule internal constructor(private val alwaysOpen: Boolean, private val days: List<List<Span>>) {
        fun isOpenAt(t: LocalDateTime): Boolean {
            if (alwaysOpen) return true
            val dow = t.dayOfWeek.value - 1
            val minute = t.hour * 60 + t.minute
            if (days[dow].any { minute >= it.start && minute < it.end }) return true
            val prev = (dow + 6) % 7
            return days[prev].any { it.end > 1440 && minute < it.end - 1440 }
        }
    }

    fun parse(raw: String?): Schedule? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (s == "24/7") return Schedule(true, emptyList())
        if (s.contains("||") || s.contains('"') || s.contains('[')) return null
        val week = MutableList(7) { emptyList<Span>() }
        var anyRule = false
        for (ruleRaw in s.split(';')) {
            val rule = ruleRaw.trim().replace(Regex("""\s*,\s*"""), ",").replace(Regex("""\s*-\s*"""), "-")
            if (rule.isEmpty()) continue
            val parts = rule.split(Regex("""\s+"""))
            val (daySel, timeSel) = when (parts.size) {
                1 -> null to parts[0]
                2 -> parts[0] to parts[1]
                else -> return null
            }
            val dayIdx: List<Int> = if (daySel == null) (0..6).toList() else parseDays(daySel) ?: return null
            val spans: List<Span> = when (timeSel.lowercase()) {
                "off", "closed" -> emptyList()
                else -> parseSpans(timeSel) ?: return null
            }
            if (daySel == null && spans.isEmpty()) return null // bare "off" is meaningless
            dayIdx.forEach { week[it] = spans }
            anyRule = true
        }
        return if (anyRule) Schedule(false, week) else null
    }

    /** True/false when [raw] is understood, null otherwise. */
    fun isOpenAt(raw: String?, at: LocalDateTime): Boolean? = parse(raw)?.isOpenAt(at)

    private fun parseDays(sel: String): List<Int>? {
        if (!DAY_SPEC.matches(sel)) return null
        val out = linkedSetOf<Int>()
        for (part in sel.split(',')) {
            val ends = part.split('-')
            val a = DAYS.indexOf(ends[0])
            val b = if (ends.size == 2) DAYS.indexOf(ends[1]) else a
            var d = a
            while (true) {
                out += d
                if (d == b) break
                d = (d + 1) % 7
            }
        }
        return out.toList()
    }

    private fun parseSpans(sel: String): List<Span>? = sel.split(',').map { part ->
        val m = SPAN.matchEntire(part) ?: return null
        val (h1, m1, h2, m2) = m.destructured.toList().map { it.toInt() }
        if (h1 > 24 || h2 > 24 || m1 > 59 || m2 > 59) return null
        val start = h1 * 60 + m1
        var end = h2 * 60 + m2
        if (start >= 1440) return null
        if (end <= start) end += 1440 // past midnight
        Span(start, end)
    }
}
