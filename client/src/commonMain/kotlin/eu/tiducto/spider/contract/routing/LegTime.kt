package eu.tiducto.spider.contract.routing

import kotlinx.serialization.Serializable

@Serializable
internal data class LegTime(
    val scheduledTime: String,
    /** Null without realtime. */
    val estimated: RealTimeEstimate?,
    /** The time at the requested `reliability`, predicted as `Stoptime.levelDeparture` and `levelArrival` are. On `start`, the departure at the level: the time to be at the stop by. On `end`, the arrival at the level. Null when `reliability` is omitted, on a walk leg, and for a live trip without a level prediction at that stop. */
    val level: LevelEstimate?
)
