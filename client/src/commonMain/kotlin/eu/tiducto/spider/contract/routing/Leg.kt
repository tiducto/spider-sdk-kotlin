package eu.tiducto.spider.contract.routing

import kotlinx.serialization.Serializable

/**
 * One walk or ride.
 */
@Serializable
internal data class Leg(
    val mode: Mode,
    val start: LegTime,
    val end: LegTime,
    /** Seconds of delay applied to this leg's arrival at the requested `reliability`: that level's percentile of the trip's recorded delay at the alighting stop on the service date's day type, from the environment's realtime history. Never below 0. At each level, no trip arrives at a stop, delay applied, before an earlier trip of the same pattern does. Null when `reliability` is omitted, when the trip has live realtime, a canceled trip included, or when there is no history, and on a walk leg. */
    val typicalArrivalDelay: Int?,
    /** Seconds of departure delay at the requested `reliability`: that level's percentile of how early the trip has departed the boarding stop on the service date's day type, from the environment's realtime history, as an offset from the scheduled departure. Never above 0. Null when `reliability` is omitted, when the trip has live realtime, a canceled trip included, or when there is no history, and on a walk leg. */
    val typicalDepartureDelay: Int?,
    /** Seconds of arrival delay at this leg's start at the requested `reliability`: that level's percentile of how late the trip has arrived at the boarding stop, `from`, on the service date's day type, from the environment's realtime history. The same history as `typicalArrivalDelay`, taken at the boarding stop instead of the alighting stop, and equal to `trip`'s `typicalArrivalDelay` for that stop at that level. It moves none of the leg's times. Never below 0. At each level, no trip arrives at a stop, delay applied, before an earlier trip of the same pattern does. Null when `reliability` is omitted, when the trip has live realtime, a canceled trip included, or when there is no history, and on a walk leg. */
    val typicalStartArrivalDelay: Int?,
    /** The realtime state of the leg's trip; `SCHEDULED` on a walk leg. */
    val realtimeState: RealtimeState,
    /** True when the leg's times include realtime. */
    val realTime: Boolean,
    /** The GTFS service date of the leg's trip, `YYYY-MM-DD`; null on a walk leg. */
    val serviceDate: String?,
    val from: Place,
    val to: Place,
    /** Null on a walk leg. */
    val route: Route?,
    /** Null on a walk leg and when the feed has none. */
    val headsign: String?,
    /** Metres. On a leg with `interlineWithPreviousLeg`, it includes the path the vehicle drives from where the previous leg's `legGeometry` ended to this leg's first stop. */
    val distance: Double,
    /** Seconds. */
    val duration: Long,
    /** Null on a walk leg. */
    val trip: Trip?,
    /** How the rider boards the leg's trip at `from`. `SCHEDULED` on a walk leg and on a leg with `interlineWithPreviousLeg`, where the rider is already on board. */
    val pickupType: PickupDropoffType,
    /** How the rider alights from the leg's trip at `to`. `SCHEDULED` on a walk leg and on a leg the next leg continues with `interlineWithPreviousLeg`, where the rider stays on board. */
    val dropoffType: PickupDropoffType,
    /** True on a transit leg ridden in the same vehicle as the previous leg: the vehicle carries on as another trip, often under another line number, and the rider stays on board. That change is not counted in `numberOfTransfers`. False on every other leg. */
    val interlineWithPreviousLeg: Boolean,
    /** The leg's path. On a leg with `interlineWithPreviousLeg`, it starts where the previous leg's `legGeometry` ended: where the vehicle drives from the previous trip's last stop to this trip's first (`trip`'s `continuesAs.handOffGeometry`), that path comes first, and `distance` includes it. */
    val legGeometry: Geometry,
    /** The vehicle running the leg's trip run, as the realtime trip update names it. A Spider extension: OTP 2.10 has no vehicle on a leg. Null on a walk leg and until a vehicle is matched to the run. */
    val vehicle: TripVehicle?
)
