package top.zotti.callstone.engine

/** The last events of the connections, to understand a problem. It stays in memory and never has the passcode. */
class Log(private val now: () -> Long) {
    /** [time] is in milliseconds since 1970. */
    class Line(val time: Long, val text: String)

    private val kept = ArrayDeque<Line>()

    @Synchronized
    fun add(text: String) {
        if (kept.size == SIZE) kept.removeFirst()
        kept += Line(now(), text)
    }

    /** From the oldest. */
    @Synchronized
    fun lines(): List<Line> = kept.toList()

    private companion object {
        const val SIZE = 500
    }
}
