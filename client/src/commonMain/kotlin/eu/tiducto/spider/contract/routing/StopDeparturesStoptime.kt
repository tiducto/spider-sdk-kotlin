package eu.tiducto.spider.contract.routing

import kotlinx.serialization.Serializable

@Serializable
internal data class StopDeparturesStoptime(
    /** Unix seconds at the start of the trip's service day; it plus a seconds field gives that time as Unix seconds. */
    val serviceDay: Long,
    /** The GTFS service date of the departure's trip, `YYYY-MM-DD`, as `Leg.serviceDate`. For a departure past 24:00 of its service day, it is the day before the departure's calendar date. */
    val serviceDate: String,
    /** Seconds after `serviceDay`. */
    val scheduledDeparture: Int,
    /** Seconds after `serviceDay`, realtime merged in; the schedule when there is none. */
    val realtimeDeparture: Int,
    /** True when `realtimeDeparture` comes from realtime. */
    val realtime: Boolean,
    val realtimeState: RealtimeState,
    /** Seconds of arrival delay at the requested `reliability`: that level's percentile of how late the trip has arrived at this stop on the service date's day type, from the environment's realtime history. Never below 0. At each level, no trip arrives at a stop, delay applied, before an earlier trip of the same pattern does. Null when `reliability` is omitted, when the trip has live realtime, a canceled trip included, or when there is no history. */
    val typicalArrivalDelay: Int?,
    /** Seconds of departure delay at the requested `reliability`: that level's percentile of how early the trip has departed this stop on the service date's day type, from the environment's realtime history, as an offset from the scheduled departure. Never above 0. Null when `reliability` is omitted, when the trip has live realtime, a canceled trip included, or when there is no history. */
    val typicalDepartureDelay: Int?,
    /** Seconds after `serviceDay`: the trip's predicted arrival at this stop at the requested `reliability`. Without live realtime, the scheduled arrival plus the level's percentile of how late the trip has arrived at this stop on the service date's day type, from the environment's realtime history; never earlier than the scheduled arrival. With live realtime, the realtime arrival plus the level's spread of the environment's realtime history (its travel and dwell times per stretch and stop) grown along the trip since the last stop the vehicle passed; never earlier than the realtime arrival. A stop without history adds no delay. Null when `reliability` is omitted, on a canceled trip, and for a live trip at a stop the vehicle has passed or without a level prediction. */
    val levelArrival: Int?,
    /** Seconds after `serviceDay`: the trip's predicted departure from this stop at the requested `reliability`. Without live realtime, the scheduled departure moved earlier by the level's percentile of how early the trip has departed this stop on the service date's day type, from the environment's realtime history; never later than the scheduled departure. With live realtime, the realtime departure moved earlier by the level's early spread of the environment's realtime history (its travel and dwell times per stretch and stop) grown along the trip since the last stop the vehicle passed; never later than the realtime departure. A stop without history moves it by nothing. Null when `reliability` is omitted, on a canceled trip, and for a live trip at a stop the vehicle has passed or without a level prediction. */
    val levelDeparture: Int?,
    /** How a rider boards here. Never `NONE`: departures nobody can board are left out. */
    val pickupType: PickupDropoffType,
    /** How a rider alights here. */
    val dropoffType: PickupDropoffType,
    /** Null when the feed has none. */
    val headsign: String?,
    /** The position in the trip of this departure, as the trip's `stopPosition`. */
    val stopPosition: Int?,
    /** The stop the departure leaves from, which tells a station's stops apart. */
    val stop: StopDeparturesStop,
    val trip: StopDeparturesTrip,
    /** The vehicle running the departure's trip run, as the realtime trip update names it. A Spider extension: OTP 2.10 has no vehicle on a departure. Null until a vehicle is matched to the run. Its `wheelchairAccessible` is the vehicle's realtime access, separate from `trip.wheelchairAccessible`, which stays the timetable's. */
    val vehicle: TripVehicle?
)
