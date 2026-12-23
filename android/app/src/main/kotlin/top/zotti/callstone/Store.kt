package top.zotti.callstone

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import top.zotti.callstone.engine.Message
import top.zotti.callstone.engine.Station
import kotlin.math.abs

/** Stations, tracks and messages on the phone, to find them again at the next start. */
class Store(context: Context) : SQLiteOpenHelper(context, "callstone.db", null, 2) {
    /** The last point of each track, to add a new one only after a movement. */
    private val last = HashMap<String, Pair<Double, Double>>()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE stations (name TEXT PRIMARY KEY, heard INTEGER NOT NULL, data TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE track (name TEXT NOT NULL, time INTEGER NOT NULL, latitude REAL NOT NULL, longitude REAL NOT NULL, " +
                "PRIMARY KEY (name, time)) WITHOUT ROWID",
        )
        createMessages(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = createMessages(db)

    private fun createMessages(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY, peer TEXT NOT NULL, data TEXT NOT NULL)")

    @Synchronized
    fun loadMessages(): List<Message> = readableDatabase.rawQuery("SELECT data FROM messages", null).use { rows ->
        buildList { while (rows.moveToNext()) add(messageFrom(JSONObject(rows.getString(0)))) }
    }

    @Synchronized
    fun saveMessages(messages: List<Message>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (message in messages) {
                val row = ContentValues()
                row.put("id", message.id)
                row.put("peer", message.peer)
                row.put("data", message.toJson().toString())
                db.insertWithOnConflict("messages", null, row, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteMessages(peer: String) {
        writableDatabase.delete("messages", "peer = ?", arrayOf(peer))
    }

    @Synchronized
    fun load(): List<Station> = readableDatabase.rawQuery("SELECT data FROM stations", null).use { rows ->
        buildList {
            while (rows.moveToNext()) {
                val station = stationFrom(JSONObject(rows.getString(0)))
                station.position?.let { last[station.name] = it.latitude to it.longitude }
                add(station)
            }
        }
    }

    /** Saves [stations] and deletes everything older than [before]. */
    @Synchronized
    fun save(stations: List<Station>, before: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (station in stations) {
                val row = ContentValues()
                row.put("name", station.name)
                row.put("heard", station.heard)
                row.put("data", station.toJson().toString())
                db.insertWithOnConflict("stations", null, row, SQLiteDatabase.CONFLICT_REPLACE)
                addToTrack(db, station)
            }
            db.delete("stations", "heard < ?", arrayOf(before.toString()))
            db.delete("track", "time < ?", arrayOf(before.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun addToTrack(db: SQLiteDatabase, station: Station) {
        val position = station.position ?: return
        val previous = last[station.name]
        // About 50 metres: below that, a fixed station with a GPS would draw a cloud of points.
        if (previous != null && abs(previous.first - position.latitude) < STEP && abs(previous.second - position.longitude) < STEP) return
        last[station.name] = position.latitude to position.longitude
        val row = ContentValues()
        row.put("name", station.name)
        row.put("time", station.located)
        row.put("latitude", position.latitude)
        row.put("longitude", position.longitude)
        db.insertWithOnConflict("track", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Points as [time, latitude, longitude], from the oldest. */
    @Synchronized
    fun track(name: String): JSONArray =
        readableDatabase.rawQuery("SELECT time, latitude, longitude FROM track WHERE name = ? ORDER BY time", arrayOf(name)).use { rows ->
            JSONArray().apply {
                while (rows.moveToNext()) put(JSONArray().put(rows.getLong(0)).put(rows.getDouble(1)).put(rows.getDouble(2)))
            }
        }

    @Synchronized
    fun clear() {
        writableDatabase.delete("stations", null, null)
        writableDatabase.delete("track", null, null)
        last.clear()
    }

    private companion object {
        const val STEP = 0.0005
    }
}
