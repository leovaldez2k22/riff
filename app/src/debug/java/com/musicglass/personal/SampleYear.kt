package com.musicglass.personal

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/*
 * Debug builds only (this file is in src/debug): an invented listener's year, so the year-end story, the Encore page and
 * the widgets can be looked at with a full year in them. Its plays are kept under a scope of their own, which no real
 * play is ever written to; switching it off deletes them.
 */
internal object SampleYear {
    const val SCOPE = "sample-year"
    private fun prefs(context: Context) = context.getSharedPreferences("debug_sample_year", Context.MODE_PRIVATE)
    fun isOn(context: Context) = prefs(context).getBoolean("on", false)
    fun start(context: Context) { encoreSampleScope = if (isOn(context)) SCOPE else null }

    class Song(val id: String, val title: String, val artist: String, val album: String, val ms: Long, val weight: Double, val from: Int, val art: String)

    private val artists = listOf("Nila Voss" to "Indie pop", "The Orchard Line" to "Folk", "Kite Season" to "Electronic", "Ode Marrow" to "Soul", "Vanta 9" to "Techno", "Hollis Fenn" to "Folk",
        "Coral Sender" to "Ambient", "Marlo Quay" to "Jazz", "Ravi Duarte" to "Bollywood", "Motor Ilse" to "Electronic", "Ines Calder" to "Singer-songwriter", "The Low Barn" to "Country",
        "Oska Rhem" to "House", "Tekla Voigt" to "Techno", "Saoirse Vale" to "Folk", "Kofi Tanaka" to "Hip hop", "Yuki Frost" to "J-pop", "Bram Okoro" to "R&B", "Petra Marsh" to "Rock", "Lotte Haddad" to "Classical",
        "Zuri Lindqvist" to "Afrobeats", "Night Ferry" to "Synth-pop", "Paper Moons" to "Indie pop", "Gold Teeth" to "Hip hop")
    private val words1 = listOf("Glass", "Paper", "Slow", "Midnight", "Golden", "Quiet", "Electric", "Lemon", "Velvet", "Static", "Northern", "Wolf", "Ghost", "Cherry", "Blue", "Honey", "Silver", "Wild")
    private val words2 = listOf("Harbour", "Tigers", "Voltage", "Moon", "Rain", "Garden", "Signal", "Avenue", "Weather", "Machine", "Letters", "Parade", "Motel", "Comet", "River", "Kitchen", "Heart", "Bird", "Train", "Paris")
    private val odd = listOf("Why?", "Where Did You Go?", "Is It Over Yet?", "LOUD", "RUN", "Love Me (Live)", "Love Me", "Love Me (Acoustic)", "Love Me (Remix)", "I Told the Moon About You and Now It Will Not Call Back", "X", "1999", "22",
        "Maria", "Dear Maria", "Santa Was Early", "Don't Go", "Don't Speak So Loud", "Haunted House", "Ghost Town", "Money in the Bank", "Queen of the Rain", "Two Hearts (feat. Kofi Tanaka)", "Summer Storm")

    fun songs(dir: File): List<Song> {
        val r = Random(46); var n = 0
        fun id() = "S%010d".format(n++)
        return artists.flatMapIndexed { a, (name, _) ->
            (0 until 14).map { i ->
                val title = if (a < 4 && i in 6..11) odd[(a * 6 + i - 6) % odd.size] else "${words1[r.nextInt(words1.size)]} ${words2[r.nextInt(words2.size)]}"
                Song(id(), title, if (i == 13) "$name, ${artists[(a + 5) % artists.size].first}" else name, "$name ${if (i < 8) "Sessions" else "at Night"}", r.nextLong(150_000, 290_000),
                    1.0 / (1 + a * .6) / (1 + i * .5), if (a % 5 == 4) 150 + r.nextInt(80) else -400, File(dir, "${(a * 2 + i / 8) % 24}.png").toURI().toString())
            }
        } + Song(id(), "The Long Walk Home", "Lotte Haddad", "Nocturnes", 17 * 60_000L, .01, -400, File(dir, "3.png").toURI().toString())
    }

    private fun covers(dir: File) {
        dir.mkdirs()
        val r = Random(9)
        repeat(24) { i ->
            val f = File(dir, "$i.png"); if (f.exists()) return@repeat
            val b = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            fun hue(s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((i * 47 + r.nextInt(50)) % 360f, s, v))
            p.shader = LinearGradient(0f, 0f, 360f, 360f, hue(.75f, .95f), hue(.85f, .35f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 360f, 360f, p); p.shader = null
            repeat(4) { p.color = hue(.6f, 1f); p.alpha = 150; val s = 40f + r.nextInt(120); c.drawCircle(r.nextInt(360).toFloat(), r.nextInt(360).toFloat(), s, p) }
            f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Writes the plays of [from] up to [today]: about two hours a day, later at weekends, with a gap, a streak and a song on repeat. */
    fun fill(context: Context, db: LibraryStateDb, today: LocalDate = LocalDate.now(), from: LocalDate = today.withDayOfYear(1).minusMonths(2)) {
        val dir = File(context.filesDir, "sample-covers"); covers(dir)
        val songs = songs(dir); val r = Random(2026); val zone = ZoneId.systemDefault()
        db.write { d ->
            d.delete("history_events", "scope=?", arrayOf(SCOPE)); encoreClear(d, SCOPE)
            val fan = HashMap<Int, Int>(); var event = 0
            var day = from
            while (!day.isAfter(today)) {
                val n = day.dayOfYear; val weekend = day.dayOfWeek.value > 5
                if (n in 221..226 || (n !in 60..130 && r.nextInt(9) == 0)) { day = day.plusDays(1); continue }
                val pool = songs.filter { n >= it.from }.map { it to it.weight * (1 + (fan[it.id.hashCode()] ?: 0) * .01) * (if ((n / 45 + it.artist.length) % 4 == 0) 3 else 1) }
                val sum = pool.sumOf { it.second }
                fun one(): Song { var x = r.nextDouble() * sum; for ((s, w) in pool) { x -= w; if (x <= 0) return s }; return pool.last().first }
                val sittings = buildList {
                    if (!weekend) add(LocalTime.of(7, 5 + r.nextInt(20)) to 5); if (r.nextInt(3) == 0) add(LocalTime.of(12, 30 + r.nextInt(5)) to 5)
                    if (weekend) add(LocalTime.of(10, r.nextInt(40)) to 12); add(LocalTime.of(18, r.nextInt(30)) to 6 + r.nextInt(5)); add(LocalTime.of(21, 30 + r.nextInt(29)) to if (weekend) 34 else 18)
                    if (n == 171) add(LocalTime.of(13, 5) to 70)
                }
                for ((time, count) in sittings) {
                    var at = day.atTime(time).atZone(zone).toInstant().toEpochMilli(); val calm = r.nextInt(3) == 0
                    val loop = if (n == 98 && count > 10) one() else null
                    repeat(count) {
                        val s = loop ?: one(); fan.merge(s.id.hashCode(), 1, Int::plus)
                        val skip = !calm && loop == null && r.nextInt(5) == 0
                        val heard = if (skip) r.nextLong(6_000, 50_000) else s.ms
                        if (at > System.currentTimeMillis()) return@repeat
                        d.insert("history_events", null, ContentValues().apply {
                            put("scope", SCOPE); put("event_id", "sample-${event++}"); put("media_id", "yt:${s.id}"); put("title", s.title); put("artist", s.artist); put("artwork", s.art); put("played_at", at)
                            put("duration_ms", s.ms); put("music", 1); put("search_text", normalizeForSearch(s.title) + "\n" + normalizeForSearch(s.artist)); put("album", s.album); put("listened_ms", heard)
                            put("ended", if (skip) EncoreEnded.SKIPPED else if (it == count - 1) EncoreEnded.STOPPED else EncoreEnded.FINISHED); put("source", EncoreSource.STREAM)
                        })
                        at += heard + 1_500
                    }
                }
                day = day.plusDays(1)
            }
            encoreRebuild(d, SCOPE)
            artists.forEach { (name, genre) -> d.insertWithOnConflict("artist_genres", null, ContentValues().apply {
                put("artist_key", name.lowercase()); put("genres", genre); put("source", "sample"); put("fetched_at", System.currentTimeMillis()) }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE) }
        }
    }

    fun set(context: Context, on: Boolean) {
        val container = AppContainer.get(context); val p = prefs(context)
        if (on) { fill(context, container.libraryState); if (!isOn(context)) p.edit().putBoolean("genres", encoreGenresOn(context)).commit(); setEncoreGenresOn(context, true) }
        else {
            container.libraryState.write { d -> d.delete("history_events", "scope=?", arrayOf(SCOPE)); encoreClear(d, SCOPE); d.delete("artist_genres", "source='sample'", null) }
            if (isOn(context)) setEncoreGenresOn(context, p.getBoolean("genres", false))
            context.getSharedPreferences("toybox", Context.MODE_PRIVATE).edit().clear().commit()
        }
        p.edit().putBoolean("on", on).commit(); start(context); container.history.changed()
    }
}

/** Chooses the sample before anything reads Encore; a provider is the first thing Android starts in a process. */
class SampleYearStart : ContentProvider() {
    override fun onCreate(): Boolean { context?.let(SampleYear::start); return true }
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

/** "Riff sample year" among the phone's apps: the sample on or off, and the story. `adb shell am start -n .../.SampleYearActivity --ez on true`. */
class SampleYearActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.hasExtra("on")) { change(intent.getBooleanExtra("on", false)); return }
        show()
    }
    private fun change(on: Boolean) {
        setContentView(TextView(this).apply { text = "One moment"; setPadding(60, 200, 60, 60) })
        Thread { runCatching { SampleYear.set(applicationContext, on) }.onFailure { android.util.Log.e("SampleYear", "sample year", it) }; runOnUiThread { if (!isDestroyed) show() } }.start()
    }
    private fun show() {
        val on = SampleYear.isOn(this)
        fun button(text: String, act: () -> Unit) = Button(this).apply { this.text = text; setOnClickListener { act() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(60, 200, 60, 60)
            addView(TextView(this@SampleYearActivity).apply { text = if (on) "Encore shows the sample year." else "Encore shows your own listening."; textSize = 18f })
            addView(button(if (on) "Back to my own listening" else "Show the sample year") { change(!on) })
            addView(button("Open this year's story") { ToyboxActivity.open(this@SampleYearActivity, LocalDate.now().year) })
            if (on) addView(button("A different story") { getSharedPreferences("toybox", Context.MODE_PRIVATE).edit().clear().commit(); ToyboxActivity.open(this@SampleYearActivity, LocalDate.now().year) })
            addView(button("Open Riff") { startActivity(Intent(this@SampleYearActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
        })
    }
}
