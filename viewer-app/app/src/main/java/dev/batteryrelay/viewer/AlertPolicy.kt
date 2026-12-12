package dev.batteryrelay.viewer

/** Decides whether a notification is due. Pure logic, so it is unit-tested. */
object AlertPolicy {
    const val NONE = ""
    const val HUB_OFFLINE = "offline"
    const val LOW_BATTERY = "low"

    /** The condition that deserves an alert right now, or [NONE]. */
    fun condition(latest: Latest, lowPercent: Int): String = when {
        latest.stale -> HUB_OFFLINE
        latest.soc <= lowPercent -> LOW_BATTERY
        else -> NONE
    }

    /** Alert only when the condition is new, so a low battery does not buzz every 15 minutes. */
    fun shouldNotify(condition: String, alreadyAlerted: String) = condition != NONE && condition != alreadyAlerted
}
