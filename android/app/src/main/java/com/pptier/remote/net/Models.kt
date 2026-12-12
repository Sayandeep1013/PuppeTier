package com.pptier.remote.net

import org.json.JSONObject

data class Laptop(val name: String, val host: String, val port: Int)

data class SlideInfo(val title: String, val kind: String, /** Skipped in the slideshow. */ val hidden: Boolean = false)

data class PollInfo(
    val phase: Int,
    val seconds: Int,
    val endsAt: Long?,
    val options: List<String>,
    val answer: Int,
)

data class Sources(
    val deckAvailable: Boolean,
    val deckName: String,
    val pptAvailable: Boolean,
    val pptRunning: Boolean,
    val pptName: String?,
    /** PuppeTier for Windows: a presentation is open in PowerPoint or LibreOffice Impress. */
    val slidesOpen: Boolean = false,
    /** "PowerPoint" or "LibreOffice Impress". */
    val slidesApp: String = "PowerPoint",
    /** The app in front on the laptop (where keys would go). */
    val frontApp: String? = null,
) {
    /** Both make sense: drive the open deck, or press keys in the app in front. */
    val canPick get() = !deckAvailable && slidesOpen
}

/** Everything the laptop says is happening right now. Sent on every change. */
data class RemoteView(
    val source: String,
    val ready: Boolean,
    val hint: String,
    val canStart: Boolean,
    val slide: Int,
    val total: Int,
    val title: String,
    val onScreen: String,
    val step: Int,
    val steps: Int,
    val nextLabel: String,
    val notes: String,
    val blank: Boolean,
    val startedAt: Long?,
    val serverNow: Long,
    val slides: List<SlideInfo>,
    val slidesKey: String,
    val thumbs: Boolean,
    val poll: PollInfo?,
    val sources: Sources,
    val host: String,
    /** "keys" mode: the app in front on the laptop that receives the presentation keys. */
    val keysApp: String?,
    /** The slides program being driven ("PowerPoint", "LibreOffice Impress"). */
    val app: String = "PowerPoint",
    /** The open presentation's file name. */
    val deckName: String = "",
    /** What the presenter pinned from the phone: "auto", "slides" or "keys". */
    val pin: String = "auto",
    /** Something the presenter should know, e.g. "Click Enable Editing in PowerPoint to see pictures and notes." */
    val note: String = "",
    /** The slide that comes next in the show, counted from 0 (hidden ones are skipped). -1 when the laptop doesn't say. */
    val nextSlide: Int = -1,
) {
    val isPowerPoint get() = source == "ppt"
    val isKeys get() = source == "keys"

    companion object {
        private fun JSONObject.longOrNull(k: String): Long? = if (isNull(k) || !has(k)) null else getLong(k)

        fun parse(text: String): RemoteView = parse(JSONObject(text))

        fun parse(o: JSONObject): RemoteView {
            val slidesJson = o.optJSONArray("slides")
            val slides = buildList {
                if (slidesJson != null) for (i in 0 until slidesJson.length()) {
                    val s = slidesJson.getJSONObject(i)
                    add(SlideInfo(s.optString("title"), s.optString("kind"), s.optBoolean("hidden")))
                }
            }
            val poll = o.optJSONObject("poll")?.let { p ->
                val opts = p.optJSONArray("options")
                PollInfo(
                    phase = p.optInt("phase"),
                    seconds = p.optInt("seconds", 10),
                    endsAt = p.longOrNull("endsAt"),
                    options = buildList { if (opts != null) for (i in 0 until opts.length()) add(opts.getString(i)) },
                    answer = p.optInt("answer"),
                )
            }
            val src = o.optJSONObject("sources")
            val ppt = src?.optJSONObject("ppt")
            val deck = src?.optJSONObject("deck")
            return RemoteView(
                source = o.optString("source", "deck"),
                ready = o.optBoolean("ready"),
                hint = o.optString("hint"),
                canStart = o.optBoolean("canStart"),
                slide = o.optInt("slide"),
                total = o.optInt("total"),
                title = o.optString("title"),
                onScreen = o.optString("onScreen"),
                step = o.optInt("step"),
                steps = o.optInt("steps"),
                nextLabel = o.optString("nextLabel"),
                notes = o.optString("notes"),
                blank = o.optBoolean("blank"),
                startedAt = o.longOrNull("startedAt"),
                serverNow = o.optLong("now", System.currentTimeMillis()),
                slides = slides,
                slidesKey = o.optString("slidesKey"),
                thumbs = o.optBoolean("thumbs"),
                poll = poll,
                sources = Sources(
                    deckAvailable = deck?.optBoolean("available", true) ?: false,
                    deckName = deck?.optString("name") ?: "Interactive slides",
                    pptAvailable = ppt?.optBoolean("available") ?: false,
                    pptRunning = ppt?.optBoolean("running") ?: false,
                    pptName = ppt?.let { if (it.isNull("name")) null else it.optString("name") },
                    slidesOpen = ppt?.optBoolean("open") ?: false,
                    slidesApp = ppt?.optString("app")?.ifBlank { null } ?: "PowerPoint",
                    frontApp = src?.optJSONObject("keys")?.let { k -> if (k.isNull("app")) null else k.optString("app") },
                ),
                host = o.optString("host"),
                keysApp = o.optJSONObject("keys")?.let { k -> if (k.isNull("app")) null else k.optString("app") },
                app = o.optString("app").ifBlank { "PowerPoint" },
                deckName = o.optString("deckName"),
                pin = o.optString("pin").ifBlank { "auto" },
                note = if (o.isNull("note")) "" else o.optString("note"),
                nextSlide = o.optInt("nextSlide", -1),
            )
        }
    }
}
