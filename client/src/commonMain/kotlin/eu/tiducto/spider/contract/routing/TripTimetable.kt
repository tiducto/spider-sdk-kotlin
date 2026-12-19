package eu.tiducto.spider.contract.routing

import kotlinx.serialization.Serializable

/**
 * One trip on one service date: its stops and times, realtime merged in. On a date without realtime the rows carry the schedule alone, and on a date the trip does not run they carry its schedule on that date.
 */
@Serializable
internal data class TripTimetable(
    val gtfsId: String,
    /** `0` or `1`, as the feed gives it; null when it gives none. */
    val directionId: String?,
    /** Null when the feed has none. */
    val tripHeadsign: String?,
    val bikesAllowed: BikesAllowed,
    val wheelchairAccessible: WheelchairBoarding,
    val route: TripRoute,
    val stoptimesForDate: List<Stoptime>,
    /** The trip's path, from its first stop to its last; null when the feed has no shapes. It never includes the path the vehicle drives to or from another trip (`continuesAs` and `continuesFrom` `handOffGeometry`). */
    val tripGeometry: TripGeometry?,
    /** The vehicle running the trip run answered (the requested `serviceDate`, and `startTime` for a frequency-based trip), as the realtime trip update names it. A Spider extension: OTP 2.10 has no vehicle on a trip. Null until a vehicle is matched to the run. Its `wheelchairAccessible` is the vehicle's realtime access, separate from this trip's `wheelchairAccessible`, which stays the timetable's. */
    val vehicle: TripVehicle?,
    /** The trip the same vehicle runs next, on which a rider stays on board: a plan that rides this trip to its last stop and on carries on with it in a leg with `interlineWithPreviousLeg`. It is the next trip of this trip's block (`block_id`) on the same service day that starts at this trip's last stop or at one close by, no earlier than this trip arrives there, or the trip `transfers.txt` names as a stay-seated transfer (`transfer_type` 4); `transfer_type` 5 rules one out. A Spider extension: OTP 2.10 has no continuation on a trip. Realtime is merged in. Null for the last trip of a block, when the next trip starts elsewhere or too early, for a frequency-based trip, when this trip or the next is canceled, and on a date this trip does not run. */
    val continuesAs: TripContinuation?,
    /** The trip the same vehicle runs right before this one, on which a rider stays on board into this trip: the trip whose `continuesAs` is this one. A Spider extension: OTP 2.10 has no continuation on a trip. Realtime is merged in. Null for the first trip of a block, when this trip starts elsewhere than where the previous one ends or before it arrives there, for a frequency-based trip, when this trip or the previous one is canceled, and on a date this trip does not run. */
    val continuesFrom: TripContinuation?
)
