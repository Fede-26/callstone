package top.zotti.callstone.engine

/**
 * Connections, packets and messages. This module does not depend on Android, so its tests run without a phone.
 */
class Engine {
    val state: State = State.IDLE

    /** The interface receives these names in lower case, and has one text for each: engine.<name> in src/locales. */
    enum class State { IDLE }
}
