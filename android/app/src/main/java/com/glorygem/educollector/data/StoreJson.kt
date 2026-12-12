package com.glorygem.educollector.data

import org.json.JSONArray
import org.json.JSONObject

/** 저장 파일(store.json) 직렬화. 필드를 더할 때는 읽기 쪽에 기본값을 두어 예전 파일도 읽히게 한다. */
internal object StoreJson {
    const val VERSION = 1

    fun write(d: StoreData): String = JSONObject()
        .put("version", VERSION)
        .put("events", JSONArray().apply { d.events.values.forEach { put(lecture(it)) } })
        .put("replays", JSONArray().apply { d.replays.values.forEach { put(replay(it)) } })
        .put("meta", JSONObject()
            .put("etags", JSONObject(d.meta.etags as Map<*, *>))
            .put("bootstrapped", d.meta.bootstrapped)
            .put("bootstrappedAt", d.meta.bootstrappedAt)
            .put("lastRun", d.meta.lastRun?.let(::run)))
        .toString()

    fun read(text: String): StoreData {
        val j = JSONObject(text)
        val d = StoreData()
        j.optJSONArray("events").forEachObject { o -> lecture(o).let { d.events[it.id] = it } }
        j.optJSONArray("replays").forEachObject { o -> replay(o).let { d.replays[it.slug] = it } }
        j.optJSONObject("meta")?.let { m ->
            m.optJSONObject("etags")?.let { e -> e.keys().forEach { k -> d.meta.etags[k] = e.getString(k) } }
            d.meta.bootstrapped = m.optBoolean("bootstrapped")
            d.meta.bootstrappedAt = m.optLong("bootstrappedAt")
            d.meta.lastRun = m.optJSONObject("lastRun")?.let(::run)
        }
        return d
    }

    // ---- 도우미 ----
    private inline fun JSONArray?.forEachObject(f: (JSONObject) -> Unit) {
        if (this == null) return
        for (i in 0 until length()) optJSONObject(i)?.let(f)
    }

    private fun JSONObject.longOrNull(k: String): Long? = if (isNull(k)) null else optLong(k)
    private fun JSONObject.strings(k: String): List<String> =
        optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
    private fun JSONObject.putOpt2(k: String, v: Any?): JSONObject = if (v == null) this else put(k, v)
    private fun arr(list: List<String>) = JSONArray().apply { list.forEach { put(it) } }

    private fun lecture(e: Lecture) = JSONObject()
        .put("id", e.id).put("source", e.source).put("title", e.title).put("url", e.url).put("host", e.host)
        .put("tags", arr(e.tags)).put("sources", arr(e.sources))
        .putOpt2("dateKind", e.dateKind).putOpt2("start", e.start).putOpt2("end", e.end)
        .putOpt2("lectureStart", e.lectureStart).putOpt2("lectureEnd", e.lectureEnd).putOpt2("registerDue", e.registerDue)
        .put("matched", e.matched).put("externalApply", e.externalApply).put("canonicalKey", e.canonicalKey)
        .put("firstSeen", e.firstSeen).put("updatedAt", e.updatedAt).put("notified", e.notified)
        .putOpt2("lectureLookupAt", e.lectureLookupAt)
        .putOpt2("reg", e.reg?.let(::reg))

    private fun lecture(o: JSONObject) = Lecture(
        id = o.optString("id"), source = o.optString("source"), title = o.optString("title"), url = o.optString("url"),
        host = o.optString("host"), tags = o.strings("tags"), sources = o.strings("sources"),
        dateKind = if (o.isNull("dateKind")) null else o.optString("dateKind"),
        start = o.longOrNull("start"), end = o.longOrNull("end"),
        lectureStart = o.longOrNull("lectureStart"), lectureEnd = o.longOrNull("lectureEnd"), registerDue = o.longOrNull("registerDue"),
        matched = o.optBoolean("matched", true), externalApply = o.optBoolean("externalApply"),
        canonicalKey = o.optString("canonicalKey"), firstSeen = o.optLong("firstSeen"), updatedAt = o.optLong("updatedAt"),
        notified = o.optBoolean("notified"), lectureLookupAt = o.longOrNull("lectureLookupAt"),
        reg = o.optJSONObject("reg")?.let(::reg),
    )

    private fun JSONObject.strOrNull(k: String): String? = if (isNull(k)) null else optString(k)

    private fun reg(r: Registration) = JSONObject()
        .put("status", r.status).putOpt2("reason", r.reason).putOpt2("method", r.method)
        .putOpt2("applyUrl", r.applyUrl).putOpt2("confirmUrl", r.confirmUrl)
        .put("attempts", r.attempts).put("updatedAt", r.updatedAt).put("notified", r.notified)

    private fun reg(o: JSONObject) = Registration(
        status = o.optString("status"), reason = o.strOrNull("reason"), method = o.strOrNull("method"),
        applyUrl = o.strOrNull("applyUrl"), confirmUrl = o.strOrNull("confirmUrl"),
        attempts = o.optInt("attempts"), updatedAt = o.optLong("updatedAt"), notified = o.optBoolean("notified"),
    )

    private fun replay(r: Replay) = JSONObject()
        .put("slug", r.slug).put("year", r.year).put("title", r.title).putOpt2("pageUrl", r.pageUrl)
        .put("playlists", JSONArray().apply { r.playlists.forEach { put(JSONObject().put("label", it.label).put("url", it.url)) } })
        .put("sessionCount", r.sessionCount).put("hasSessionFile", r.hasSessionFile).put("tags", arr(r.tags))
        .put("host", r.host).put("date", r.date)
        .put("sessions", JSONArray().apply {
            r.sessions.forEach {
                put(JSONObject().put("title", it.title).putOpt2("url", it.url).put("speakers", it.speakers).put("track", it.track).put("duration", it.duration))
            }
        })
        .putOpt2("sessionsFetchedAt", r.sessionsFetchedAt).put("firstSeen", r.firstSeen).put("notified", r.notified)

    private fun replay(o: JSONObject) = Replay(
        slug = o.optString("slug"), year = o.optInt("year"), title = o.optString("title"),
        pageUrl = if (o.isNull("pageUrl")) null else o.optString("pageUrl"),
        playlists = buildList { o.optJSONArray("playlists").forEachObject { add(Link(it.optString("label"), it.optString("url"))) } },
        sessionCount = o.optInt("sessionCount"), hasSessionFile = o.optBoolean("hasSessionFile"), tags = o.strings("tags"),
        host = o.optString("host"), date = o.optString("date"),
        sessions = buildList {
            o.optJSONArray("sessions").forEachObject {
                add(Session(it.optString("title"), if (it.isNull("url")) null else it.optString("url"), it.optString("speakers"), it.optString("track"), it.optString("duration")))
            }
        },
        sessionsFetchedAt = o.longOrNull("sessionsFetchedAt"), firstSeen = o.optLong("firstSeen"), notified = o.optBoolean("notified"),
    )

    private fun run(r: RunResult) = JSONObject()
        .put("reason", r.reason).put("startedAt", r.startedAt).put("finishedAt", r.finishedAt)
        .put("newLectures", r.newLectures).put("newReplays", r.newReplays).put("errors", arr(r.errors))
        .put("registered", r.registered).put("manual", r.manual)

    private fun run(o: JSONObject) = RunResult(
        o.optString("reason"), o.optLong("startedAt"), o.optLong("finishedAt"),
        o.optInt("newLectures"), o.optInt("newReplays"), o.strings("errors"),
        o.optInt("registered"), o.optInt("manual"),
    )
}
