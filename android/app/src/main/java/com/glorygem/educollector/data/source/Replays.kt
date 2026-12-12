package com.glorygem.educollector.data.source

import com.glorygem.educollector.data.Link
import com.glorygem.educollector.data.Replay
import com.glorygem.educollector.data.Session
import com.glorygem.educollector.data.shortHash

/**
 * 다시보기 — brave-people/Dev-Event-Replay.
 * README 연도별 표(행사 | 다시보기 | 세션 | 분류 | 주최 | 일시)와 events/<slug>.md 의 세션 표.
 */
object Replays {
    const val README = "https://raw.githubusercontent.com/brave-people/Dev-Event-Replay/main/README.md"
    const val EVENT_BASE = "https://raw.githubusercontent.com/brave-people/Dev-Event-Replay/main/events/"

    private val LINK_RE = Regex("""\[((?:[^\]\\]|\\.)*)]\(([^)\s]+)\)""")

    /** 이스케이프되지 않은 | 로 표 행을 나눈다. */
    fun splitRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '\\' && line.getOrNull(i + 1) == '|' -> { cur.append('|'); i++ }
                c == '|' -> { cells += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        cells += cur.toString().trim()
        if (cells.firstOrNull() == "") cells.removeAt(0)
        if (cells.lastOrNull() == "") cells.removeAt(cells.lastIndex)
        return cells
    }

    private fun unescape(s: String) = s.replace(Regex("""\\(.)"""), "$1")
    private fun links(cell: String) = LINK_RE.findAll(cell).map { Link(unescape(it.groupValues[1]), it.groupValues[2]) }.toList()
    private fun tagsOf(cell: String) = Regex("`([^`]+)`").findAll(cell).map { it.groupValues[1] }.toList()
    private fun plain(cell: String) = unescape(cell.replace(LINK_RE, "$1")).trim()

    fun parseReadme(markdown: String): List<Replay> {
        val out = mutableListOf<Replay>()
        var year: Int? = null
        for (line in markdown.lines()) {
            Regex("""^##\s+(\d{4})년""").find(line)?.let { year = it.groupValues[1].toInt() }
            if (line.startsWith("## ")) {
                if (!Regex("""^##\s+\d{4}년""").containsMatchIn(line)) year = null
                continue
            }
            val y = year ?: continue
            if (!line.startsWith("|") || Regex("""^\|\s*-""").containsMatchIn(line) || Regex("""^\|\s*행사\s*\|""").containsMatchIn(line)) continue
            val cells = splitRow(line)
            if (cells.size < 6) continue
            val (nameCell, replayCell, sessionCell, tagCell, hostCell, dateCell) = cells
            val sessionLink = links(sessionCell).firstOrNull()
            val slugMatch = sessionLink?.let { Regex("""events/([^/]+)\.md$""").find(it.url) }
            val title = plain(nameCell)
            val count = Regex("""(\d[\d,]*)\s*개""").find(sessionCell)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: 0
            out += Replay(
                slug = slugMatch?.groupValues?.get(1) ?: "x-${shortHash("$y:$title")}",
                year = y,
                title = title,
                pageUrl = links(nameCell).firstOrNull()?.url,
                playlists = links(replayCell),
                sessionCount = count,
                hasSessionFile = slugMatch != null,
                tags = tagsOf(tagCell),
                host = plain(hostCell),
                date = if (dateCell == "-") "" else plain(dateCell),
            )
        }
        return out
    }

    /** events/<slug>.md → 세션 목록. 표 머리글로 열 위치를 정한다. */
    fun parseEvent(markdown: String): List<Session> {
        val lines = markdown.lines()
        val headerIdx = lines.indexOfFirst { Regex("""^\|\s*세션\s*\|""").containsMatchIn(it) }
        if (headerIdx < 0) return emptyList()
        val header = splitRow(lines[headerIdx])
        val iTitle = header.indexOf("세션")
        val iSpeaker = header.indexOf("발표자")
        val iTrack = header.indexOf("트랙")
        val iLen = header.indexOf("길이")
        val out = mutableListOf<Session>()
        for (line in lines.drop(headerIdx + 2)) {
            if (!line.startsWith("|")) break
            val cells = splitRow(line)
            fun cell(i: Int) = if (i >= 0) cells.getOrElse(i) { "" } else ""
            val link = links(cell(iTitle)).firstOrNull()
            out += Session(
                title = link?.label ?: plain(cell(iTitle)),
                url = link?.url,
                speakers = plain(cell(iSpeaker)),
                track = plain(cell(iTrack)),
                duration = plain(cell(iLen)),
            )
        }
        return out
    }

    private operator fun <T> List<T>.component6() = this[5]
}
