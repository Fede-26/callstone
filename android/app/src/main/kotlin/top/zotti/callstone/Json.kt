package top.zotti.callstone

import org.json.JSONObject
import top.zotti.callstone.engine.Station
import top.zotti.callstone.engine.connection.AprsIs
import top.zotti.callstone.engine.protocol.MicE
import top.zotti.callstone.engine.protocol.Position

/** The same format goes to the interface (see src/lib/engine.ts) and to the database. Null values are left out. */
fun Station.toJson(): JSONObject = JSONObject()
    .put("name", name)
    .putOpt("sender", sender)
    .put("heard", heard)
    .put("packets", packets)
    .put("raw", raw)
    .putOpt("located", located)
    .putOpt("status", status)
    .put("live", live)
    .putOpt("position", position?.toJson())

private fun Position.toJson() = JSONObject()
    .put("latitude", latitude)
    .put("longitude", longitude)
    .put("symbol", symbol)
    .put("comment", comment)
    .put("ambiguity", ambiguity)
    .putOpt("course", course)
    .putOpt("speedKmh", speedKmh)
    .putOpt("altitudeM", altitudeM)
    .putOpt("status", status?.name)

fun stationFrom(json: JSONObject) = Station(
    name = json.getString("name"),
    sender = json.text("sender"),
    heard = json.getLong("heard"),
    packets = json.getInt("packets"),
    raw = json.getString("raw"),
    position = json.optJSONObject("position")?.let(::positionFrom),
    located = if (json.has("located")) json.getLong("located") else null,
    status = json.text("status"),
    live = json.getBoolean("live"),
)

private fun positionFrom(json: JSONObject) = Position(
    latitude = json.getDouble("latitude"),
    longitude = json.getDouble("longitude"),
    symbol = json.getString("symbol"),
    comment = json.getString("comment"),
    ambiguity = json.getInt("ambiguity"),
    course = if (json.has("course")) json.getInt("course") else null,
    speedKmh = json.number("speedKmh"),
    altitudeM = json.number("altitudeM"),
    status = json.text("status")?.let(MicE.Status::valueOf),
)

private fun JSONObject.text(key: String) = if (has(key)) getString(key) else null

private fun JSONObject.number(key: String) = if (has(key)) getDouble(key) else null

/** [since] is when the state began. */
fun AprsIs.State?.toJson(since: Long): JSONObject {
    val json = JSONObject().put("since", since)
    return when (this) {
        null, AprsIs.State.Closed -> json.put("state", "off")
        AprsIs.State.Connecting -> json.put("state", "connecting")
        is AprsIs.State.Connected -> json.put("state", "connected").put("server", server)
        is AprsIs.State.Waiting -> json.put("state", "waiting").put("reason", reason.name.lowercase()).put("retry", since + milliseconds)
    }
}
