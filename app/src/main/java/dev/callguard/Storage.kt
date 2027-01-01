package dev.callguard

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.database.sqlite.SQLiteStatement
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

private fun JSONArray.strings() = List(length()) { getString(it) }
private fun <T> JSONArray.objects(parse: (JSONObject) -> T) = List(length()) { parse(getJSONObject(it)) }

private fun Config.encode() = JSONObject().put("active", active)
    .put("profiles", JSONArray(profiles.map {
        JSONObject().put("id", it.id).put("name", it.name).put("region", it.region.name)
            .put("strict", it.strict).put("contacts", it.contacts).put("action", it.action.name)
            .put("enabled", JSONArray(it.enabled)).put("identify", it.identify)
            .put("online", it.online).put("votes", it.votes).put("dualRegion", it.dualRegion)
    }))
    .put("libraries", JSONArray(libraries.map {
        JSONObject().put("id", it.id).put("name", it.name).put("allow", it.allow)
            .put("patterns", JSONArray(it.patterns))
    })).toString()

private fun decode(json: String): Config {
    val obj = JSONObject(json)
    return Config(obj.getString("active"), obj.getJSONArray("profiles").objects {
        Profile(it.getString("id"), it.getString("name"), Region.valueOf(it.getString("region")),
            it.getBoolean("strict"), it.getBoolean("contacts"), Action.valueOf(it.getString("action")),
            it.getJSONArray("enabled").strings().toSet(), it.getBoolean("identify"),
            it.getBoolean("online"), it.getInt("votes"), it.optBoolean("dualRegion"))
    }, obj.getJSONArray("libraries").objects {
        Library(it.getString("id"), it.getString("name"), it.getBoolean("allow"),
            it.getJSONArray("patterns").strings())
    })
}

data class Feed(val count: Int, val ae: Int, val cn: Int, val updated: Long, val version: Long)
data class Event(val time: Long, val message: String, val number: String?)

class Storage private constructor(context: Context) : SQLiteOpenHelper(context, "screen.db", null, 2) {
    companion object {
        @Volatile private var instance: Storage? = null
        fun get(context: Context): Storage = instance ?: synchronized(this) {
            instance ?: Storage(context.applicationContext).also { instance = it }
        }
    }

    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE config(id INTEGER PRIMARY KEY, data TEXT NOT NULL)")
        db.execSQL("INSERT INTO config VALUES(1, ?)", arrayOf(Config.initial().encode()))
        db.execSQL("CREATE TABLE numbers(phone TEXT, source TEXT, votes INTEGER, rating TEXT, PRIMARY KEY(phone, source))")
        db.execSQL("CREATE TABLE feeds(source TEXT PRIMARY KEY, updated INTEGER, version INTEGER)")
        db.execSQL("CREATE TABLE events(id INTEGER PRIMARY KEY, time INTEGER, message TEXT, number TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("ALTER TABLE events ADD COLUMN number TEXT")
    }

    fun config() = readableDatabase.rawQuery("SELECT data FROM config WHERE id=1", null).use {
        check(it.moveToFirst()) { "未找到配置集" }
        decode(it.getString(0))
    }

    fun save(next: Config) {
        check(next.profiles.any { it.id == next.active }) { "请先选择其他配置集" }
        val row = ContentValues().apply { put("data", next.encode()) }
        check(writableDatabase.update("config", row, "id=1", null) == 1) { "配置未保存" }
    }

    fun match(number: String, votes: Int): String? {
        readableDatabase.rawQuery("SELECT source, votes, rating FROM numbers WHERE phone=?", arrayOf(number)).use {
            while (it.moveToNext()) {
                if (it.getString(0) == "file") return "本地骚扰库"
                if (Reputation(number, it.getInt(1), it.getString(2)).blocks(number, votes))
                    return "PhoneBlock 离线 · ${it.getInt(1)} 票"
            }
        }
        return null
    }

    fun feed(source: String) = readableDatabase.rawQuery(
        """SELECT COUNT(n.phone), SUM(n.phone LIKE '+971%'), SUM(n.phone LIKE '+86%'),
           f.updated, f.version FROM feeds f LEFT JOIN numbers n ON f.source=n.source WHERE f.source=?""",
        arrayOf(source)
    ).use {
        it.moveToFirst()
        Feed(it.getInt(0), it.getInt(1), it.getInt(2), it.getLong(3), it.getLong(4))
    }

    fun log(event: Event) {
        writableDatabase.execSQL("INSERT INTO events(time,message,number) VALUES(?,?,?)",
            arrayOf(event.time, event.message, event.number))
        writableDatabase.execSQL("DELETE FROM events WHERE id <= (SELECT MAX(id)-100 FROM events)")
    }

    fun events() = readableDatabase.rawQuery("SELECT time,message,number FROM events ORDER BY id DESC LIMIT 100", null).use {
        buildList { while (it.moveToNext()) add(Event(it.getLong(0), it.getString(1), it.getString(2))) }
    }

    fun clearEvents() { writableDatabase.delete("events", null, null) }

    // Readers keep the previous complete data set until the import commits.
    fun update(source: String, replace: Boolean, load: ((Reputation) -> Unit) -> Long) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            if (replace) db.delete("numbers", "source=?", arrayOf(source))
            val version = db.compileStatement("INSERT OR REPLACE INTO numbers VALUES(?,?,?,?)").use { statement ->
                load { entry ->
                    if (entry.votes == 0) {
                        db.delete("numbers", "source=? AND phone=?", arrayOf(source, entry.number))
                    } else {
                        statement.putEntry(entry, source)
                    }
                }
            }
            db.execSQL("INSERT OR REPLACE INTO feeds VALUES(?,?,?)",
                arrayOf<Any>(source, System.currentTimeMillis(), version))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun SQLiteStatement.putEntry(entry: Reputation, source: String) {
        bindString(1, entry.number)
        bindString(2, source)
        bindLong(3, entry.votes.toLong())
        bindString(4, entry.rating)
        executeInsert()
    }

    fun importFile(input: InputStream) = update("file", true) { add ->
        var count = 0
        input.bufferedReader().useLines { lines ->
            lines.forEachIndexed { index, line ->
                val value = line.removePrefix("\uFEFF").substringBefore(',').trim().trim('"')
                if (value.isEmpty() || value.startsWith("#") || (index == 0 && value == "phone")) return@forEachIndexed
                require(value.startsWith("+")) { "第 ${index + 1} 行缺少 + 和国家码" }
                val number = requireNotNull(Numbers.normalize(value, Region.AE)) { "第 ${index + 1} 行号码格式错误" }
                add(Reputation(number, 1, "LOCAL"))
                count++
            }
        }
        require(count > 0) { "文件中没有有效号码，原库保持不变" }
        0L
    }
}
