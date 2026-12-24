package top.zotti.callstone

import org.json.JSONObject
import top.zotti.callstone.engine.Coverage
import top.zotti.callstone.engine.Message
import top.zotti.callstone.engine.Point
import top.zotti.callstone.engine.Station
import top.zotti.callstone.engine.connection.Link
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
    .putOpt("onAir", onAir)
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
    onAir = if (json.has("onAir")) json.getLong("onAir") else null,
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

fun Message.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("peer", peer)
    .put("text", text)
    .putOpt("number", number)
    .put("time", time)
    .put("state", state.name.lowercase())
    .put("attempts", attempts)
    .put("next", next)

fun messageFrom(json: JSONObject) = Message(
    id = json.getLong("id"),
    peer = json.getString("peer"),
    text = json.getString("text"),
    number = json.text("number"),
    time = json.getLong("time"),
    state = Message.State.valueOf(json.getString("state").uppercase()),
    attempts = json.getInt("attempts"),
    next = json.getLong("next"),
)

fun Coverage.toJson(): JSONObject = JSONObject()
    .put("testing", testing)
    .putOpt("gateway", heard?.gateway)
    .putOpt("heard", heard?.time)
    .putOpt("silent", silent)

fun Point.toJson(): JSONObject = JSONObject()
    .put("name", name)
    .put("latitude", latitude)
    .put("longitude", longitude)
    .put("symbol", symbol)
    .put("comment", comment)
    .put("since", since)
    .put("until", until)
    .putOpt("sent", sent)
    .put("next", next)
    .put("removed", removed)
    .put("removals", removals)
    .putOpt("owner", owner)

fun pointFrom(json: JSONObject) = Point(
    name = json.getString("name"),
    latitude = json.getDouble("latitude"),
    longitude = json.getDouble("longitude"),
    symbol = json.getString("symbol"),
    comment = json.getString("comment"),
    since = json.getLong("since"),
    until = json.getLong("until"),
    sent = if (json.has("sent")) json.getLong("sent") else null,
    next = json.getLong("next"),
    removed = json.getBoolean("removed"),
    removals = json.getInt("removals"),
    owner = json.text("owner"),
)

private fun JSONObject.text(key: String) = if (has(key)) getString(key) else null

private fun JSONObject.number(key: String) = if (has(key)) getDouble(key) else null

/** [since] is when the state began. */
fun Link.State?.toJson(since: Long): JSONObject {
    val json = JSONObject().put("since", since)
    return when (this) {
        null, Link.State.Closed -> json.put("state", "off")
        Link.State.Connecting -> json.put("state", "connecting")
        is Link.State.Connected -> json.put("state", "connected").put("server", server).put("verified", verified)
        is Link.State.Waiting -> json.put("state", "waiting").put("reason", reason.name.lowercase()).put("retry", since + milliseconds)
    }
}
