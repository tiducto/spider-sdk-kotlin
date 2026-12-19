package eu.tiducto.spider.client

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

class SpiderRouting(
    private val baseUrl: String,
    apiKey: String,
    retry: RetryConfig? = null,
    logging: LoggingConfig = LoggingConfig(),
) {
    private val log = logging.buildLog()
    private val routing = RoutingClient(baseUrl, apiKey, retry, log)

    /**
     * One page of itineraries. [allowedTransitModes] restricts routing to those modes, and [excludedTransitModes]
     * keeps it off those modes while every other mode, including one the API adds later, stays usable. Use one of
     * them: both non-empty returns [SpiderError.BadRequest] for `modes.transit` without a request. Null or empty
     * means no filter, and [TransitMode.WALK] and [TransitMode.UNKNOWN] are ignored in either. [preferences] tunes
     * walking, transfers, boarding and each mode's reluctance and leaves out routes or agencies; null keeps the
     * environment's defaults.
     * [transitOnly] leaves out every itinerary without a transit leg, such as walking the whole way.
     * [numberOfItineraries] is how many itineraries the page holds at most, from 1 up to the environment's itinerary
     * limit; null means the limit. The API rejects a value out of range, never clamps it.
     * [planNext] and [planPrevious] resend the same filters, preferences, [transitOnly] and [numberOfItineraries].
     */
    suspend fun plan(
        origin: Location,
        destination: Location,
        time: RouteTime = RouteTime.DepartAt(Clock.System.now()),
        via: List<ViaLocation> = emptyList(),
        allowedTransitModes: Set<TransitMode>? = null,
        maxTransfers: Int? = null,
        searchWindow: Duration = 1.hours,
        wheelchairAccessible: Boolean = false,
        reliability: Reliability? = null,
        excludedTransitModes: Set<TransitMode>? = null,
        preferences: RoutePreferences? = null,
        transitOnly: Boolean = false,
        numberOfItineraries: Int? = null,
    ): SpiderResult<Route> = page(
        PlanRequest(
            origin, destination, time, via,
            allowedTransitModes, maxTransfers, searchWindow, wheelchairAccessible, reliability, excludedTransitModes,
            preferences, transitOnly, numberOfItineraries,
        ),
    )

    /**
     * Plans the next window of itineraries (later departures). Returns null if no next window is available.
     * [numberOfItineraries] sizes this page as in [plan]; it defaults to the one [prev] was asked with, and the
     * pages after this one keep it.
     */
    suspend fun planNext(
        prev: Route,
        numberOfItineraries: Int? = prev.request.numberOfItineraries,
    ): SpiderResult<Route>? =
        if (!prev.pageInfo.hasNextPage) null
        else page(prev.request.copy(numberOfItineraries = numberOfItineraries), after = prev.pageInfo.endCursor)

    /**
     * Plans the previous window of itineraries (earlier departures). Returns null if no previous window is available.
     * [numberOfItineraries] sizes this page as in [plan]; it defaults to the one [prev] was asked with, and the
     * pages before this one keep it.
     */
    suspend fun planPrevious(
        prev: Route,
        numberOfItineraries: Int? = prev.request.numberOfItineraries,
    ): SpiderResult<Route>? =
        if (!prev.pageInfo.hasPreviousPage) null
        else page(prev.request.copy(numberOfItineraries = numberOfItineraries), before = prev.pageInfo.startCursor)

    // Each page is one search window, holding at most numberOfItineraries (null: the environment's result
    // count); `before`/`after` walk the windows.
    private suspend fun page(
        request: PlanRequest,
        before: String? = null,
        after: String? = null,
    ): SpiderResult<Route> = context(log) {
        spiderCall(
            tag = "SpiderRouting",
            message = {
                "plan failed against $baseUrl (origin=${request.origin} destination=${request.destination} before=$before after=$after)"
            },
        ) {
            routing.planConnection(request, before = before, after = after)
        }
    }

    /**
     * Streams itineraries over Server-Sent Events as the router sweeps the search window forward, emitting
     * them as they finalize instead of one batched page. Cold and cancellable: collection starts the request,
     * cancelling it stops the sweep. Each [PlanStreamEvent.Result] carries itineraries with realtime delays
     * already applied to their legs; a terminal [PlanStreamEvent.Done] then carries the continuation cursors
     * and any routing errors (or a terminal [PlanStreamEvent.Failure]).
     *
     * [targetResults] is how many itineraries the sweep aims for, from 1 up to the environment's result
     * count. [maxWindow] is how far the sweep may search, in either direction: at least 2 hours, up to the
     * environment's search-window limit. Both are required. A [maxWindow] under 2 hours ends the stream in a
     * [PlanStreamEvent.Failure] with [SpiderError.BadRequest] before any request; the API rejects values over
     * the environment's limits the same way. [reliability] plans arrivals with typical delays, and
     * [allowedTransitModes] / [excludedTransitModes] filter modes, [transitOnly] leaves out itineraries without a
     * transit leg and [preferences] tunes the search, as in [plan];
     * a continuation must repeat them, since its cursor carries only the time and the window it continues.
     *
     * To continue, call [planStreamNext] with `after` = [PlanStreamEvent.Done]'s [RoutePageInfo.endCursor]
     * (or [planStreamPrevious] with `before` = [RoutePageInfo.startCursor] to walk earlier). For a single
     * batched page instead, use [plan].
     */
    fun planStream(
        origin: Location,
        destination: Location,
        time: RouteTime = RouteTime.DepartAt(Clock.System.now()),
        via: List<ViaLocation> = emptyList(),
        allowedTransitModes: Set<TransitMode>? = null,
        maxTransfers: Int? = null,
        wheelchairAccessible: Boolean = false,
        targetResults: Int,
        maxWindow: Duration,
        reliability: Reliability? = null,
        excludedTransitModes: Set<TransitMode>? = null,
        preferences: RoutePreferences? = null,
        transitOnly: Boolean = false,
    ): Flow<PlanStreamEvent> = stream(
        origin, destination, time, via, allowedTransitModes, maxTransfers,
        wheelchairAccessible, targetResults, maxWindow, reliability, excludedTransitModes, preferences, transitOnly,
        before = null, after = null,
    )

    /**
     * Continues a [planStream] sweep into the next window (later departures) from [after] = a prior
     * [PlanStreamEvent.Done]'s [RoutePageInfo.endCursor] (call this when its [RoutePageInfo.hasNextPage] is
     * set). The inputs are repeated so [targetResults] / [maxWindow] etc. can differ per continuation.
     */
    fun planStreamNext(
        origin: Location,
        destination: Location,
        time: RouteTime = RouteTime.DepartAt(Clock.System.now()),
        via: List<ViaLocation> = emptyList(),
        allowedTransitModes: Set<TransitMode>? = null,
        maxTransfers: Int? = null,
        wheelchairAccessible: Boolean = false,
        targetResults: Int,
        maxWindow: Duration,
        after: String,
        reliability: Reliability? = null,
        excludedTransitModes: Set<TransitMode>? = null,
        preferences: RoutePreferences? = null,
        transitOnly: Boolean = false,
    ): Flow<PlanStreamEvent> = stream(
        origin, destination, time, via, allowedTransitModes, maxTransfers,
        wheelchairAccessible, targetResults, maxWindow, reliability, excludedTransitModes, preferences, transitOnly,
        before = null, after = after,
    )

    /**
     * Continues a [planStream] sweep into the previous window (earlier departures) from [before] = a prior
     * [PlanStreamEvent.Done]'s [RoutePageInfo.startCursor] (call this when its [RoutePageInfo.hasPreviousPage]
     * is set). The inputs are repeated so [targetResults] / [maxWindow] etc. can differ per continuation.
     */
    fun planStreamPrevious(
        origin: Location,
        destination: Location,
        time: RouteTime = RouteTime.DepartAt(Clock.System.now()),
        via: List<ViaLocation> = emptyList(),
        allowedTransitModes: Set<TransitMode>? = null,
        maxTransfers: Int? = null,
        wheelchairAccessible: Boolean = false,
        targetResults: Int,
        maxWindow: Duration,
        before: String,
        reliability: Reliability? = null,
        excludedTransitModes: Set<TransitMode>? = null,
        preferences: RoutePreferences? = null,
        transitOnly: Boolean = false,
    ): Flow<PlanStreamEvent> = stream(
        origin, destination, time, via, allowedTransitModes, maxTransfers,
        wheelchairAccessible, targetResults, maxWindow, reliability, excludedTransitModes, preferences, transitOnly,
        before = before, after = null,
    )

    private fun stream(
        origin: Location,
        destination: Location,
        time: RouteTime,
        via: List<ViaLocation>,
        allowedTransitModes: Set<TransitMode>?,
        maxTransfers: Int?,
        wheelchairAccessible: Boolean,
        targetResults: Int,
        maxWindow: Duration,
        reliability: Reliability?,
        excludedTransitModes: Set<TransitMode>?,
        preferences: RoutePreferences?,
        transitOnly: Boolean,
        before: String?,
        after: String?,
    ): Flow<PlanStreamEvent> = routing.planConnectionStream(
        request = PlanRequest(
            origin = origin,
            destination = destination,
            time = time,
            via = via,
            allowedTransitModes = allowedTransitModes,
            maxTransfers = maxTransfers,
            wheelchairAccessible = wheelchairAccessible,
            reliability = reliability,
            excludedTransitModes = excludedTransitModes,
            preferences = preferences,
            transitOnly = transitOnly,
        ),
        targetResults = targetResults,
        maxWindow = maxWindow,
        before = before,
        after = after,
    )

    /**
     * The departures board for a stop or station. [numberOfDepartures] (default 30) is capped by the
     * environment. [timeRange] (default 24 hours) is how far ahead of [startTime] (null = now) to look: above
     * zero and at most 24 hours, else [SpiderError.BadRequest] without a request. [reliability] is the level the
     * typical delays and level times of each [Departure] are given at; null leaves them null. The other times don't
     * depend on it.
     *
     * [excludedModes] leaves out every departure whose [Departure.mode] is in it. The API drops them before it
     * counts [numberOfDepartures], so the board still holds up to [numberOfDepartures] departures of the other
     * modes, and so does each later board paged by [startTime]. Null or empty leaves out nothing; [TransitMode.WALK]
     * and [TransitMode.UNKNOWN] aren't transit modes and are ignored.
     *
     * The rows of [stopDepartures], without the stop or station they belong to.
     */
    suspend fun departures(
        id: String,
        numberOfDepartures: Int = 30,
        startTime: Instant? = null,
        timeRange: Duration = 24.hours,
        reliability: Reliability? = null,
        excludedModes: Set<TransitMode>? = null,
    ): SpiderResult<ImmutableList<Departure>> =
        when (val result = stopDepartures(id, numberOfDepartures, startTime, timeRange, reliability, excludedModes)) {
            is SpiderResult.Success -> SpiderResult.Success(result.data.departures)
            is SpiderResult.Error -> result
        }

    /**
     * The departures of a stop or station with the stop or station itself: its [StopDepartures.gtfsId], name and
     * wheelchair boarding, and for a stop the [StopDepartures.parentStation] it belongs to, whose
     * [ParentStation.gtfsId] asks for the whole station's departures. The parameters and the rows are those of
     * [departures]. An id that resolves to no stop or station is an error, as in [departures].
     */
    suspend fun stopDepartures(
        id: String,
        numberOfDepartures: Int = 30,
        startTime: Instant? = null,
        timeRange: Duration = 24.hours,
        reliability: Reliability? = null,
        excludedModes: Set<TransitMode>? = null,
    ): SpiderResult<StopDepartures> = context(log) {
        spiderCall(tag = "SpiderRouting", message = { "departures failed against $baseUrl (stopId=$id)" }) {
            routing.stopDepartures(id, numberOfDepartures, startTime, timeRange, reliability, excludedModes)
        }
    }

    /**
     * One trip run: [tripId] on the GTFS [serviceDate], formatted "YYYY-MM-DD" (take it from
     * [Departure.serviceDate] or [Leg.serviceDate]). A malformed date returns [SpiderError.BadRequest] without a
     * request. [reliability] is the level the typical delays and level times of each [TripStop] are given at;
     * null leaves them null. The other times don't depend on it.
     *
     * [startTime] picks the run of a frequency-based trip (`frequencies.txt`) by its start time, the time it leaves
     * the trip's first stop: a GTFS time `H:MM:SS` or `HH:MM:SS`, hours up to 99, the same value as
     * [LiveVehicle.startTime] and [TripUpdate.startTime]. Null or empty sends nothing and answers the trip's first
     * run on [serviceDate]; a trip without frequencies has one run. A value of another form returns
     * [SpiderError.BadRequest] without a request, and one no run starts at is answered as an unknown trip.
     */
    suspend fun trip(
        tripId: String,
        serviceDate: String,
        reliability: Reliability? = null,
        startTime: String? = null,
    ): SpiderResult<TripDetails> = context(log) {
        spiderCall(tag = "SpiderRouting", message = { "trip failed against $baseUrl (tripId=$tripId)" }) {
            routing.trip(tripId, serviceDate, reliability, startTime)
        }
    }

    /**
     * The delay history at one stop of one trip run, at every [Reliability] level: [tripId] on the GTFS
     * [serviceDate] ("YYYY-MM-DD"), at the stop whose [TripStop.stopPosition] is [stopPosition]. A malformed date
     * returns [SpiderError.BadRequest] without a request.
     *
     * The values are history only, so live realtime never changes them: they are present for a live trip whose
     * [TripStop.typicalArrivalDelay] is null. For a trip without live realtime they equal [trip]'s
     * [TripStop.typicalArrivalDelay] and [TripStop.typicalDepartureDelay] at that level wherever those are not
     * null. A level with no shift is zero. The result is null when the trip id resolves to no trip, the stop
     * position is not on the trip, or there is no history.
     *
     * [startTime] picks the run of a frequency-based trip as in [trip]; null or empty sends nothing and answers the
     * first run. A value of another form returns [SpiderError.BadRequest] without a request, and one no run starts
     * at gives null.
     */
    suspend fun estimatedDelays(
        tripId: String,
        serviceDate: String,
        stopPosition: Int,
        startTime: String? = null,
    ): SpiderResult<EstimatedDelays?> = context(log) {
        spiderCall(tag = "SpiderRouting", message = { "estimatedDelays failed against $baseUrl (tripId=$tripId)" }) {
            routing.estimatedDelays(tripId, serviceDate, stopPosition, startTime)
        }
    }

    // Pre-warms this surface's connection pool by hitting {baseUrl}/ping. Best-effort, never throws.
    // Exposed on the public API through SpiderClient.warmup(); trip planning (plan/planStream) shares
    // this pool, so warming it here is what makes the first real call ride an already-open connection.
    internal suspend fun warmup(): Duration = routing.warmup()
}

/** Optional configuration for the routing surface. Apply it via `SpiderClient(...) { routing { … } }`. */
class RoutingConfig : SurfaceConfig()

sealed interface Location {
    data class Coordinate(val latitude: Double, val longitude: Double) : Location
    data class Stop(val id: String) : Location
}

/**
 * A stop the itinerary must go through. The journey takes the via locations in the order given, and [PassThrough]
 * and [Visit] may be mixed in one request. How many via locations a request may carry is an environment setting.
 * An unknown stop id comes back as a [RoutingError] with [RoutingErrorCode.LOCATION_NOT_FOUND] and
 * [InputField.VIA].
 */
sealed interface ViaLocation {
    /**
     * The journey passes one of [stopIds] (1 to 10): on board, alighting there, or starting there. A stop where
     * the vehicle doesn't let passengers off isn't passed on board, and walking there to board isn't a pass.
     */
    data class PassThrough(val stopIds: List<String>) : ViaLocation {
        constructor(stopId: String) : this(listOf(stopId))
    }

    /**
     * Passenger must be at [location] (becomes a leg boundary), which must be a [Location.Stop]; a
     * [Location.Coordinate] returns [SpiderError.BadRequest] for `via` without a request. [minimumWaitTime]
     * (0 to 1 hour) forces at least that dwell between arriving and leaving the via stop.
     */
    data class Visit(
        val location: Location,
        val minimumWaitTime: Duration = Duration.ZERO,
    ) : ViaLocation
}

sealed interface RouteTime {
    val time: Instant
    data class DepartAt(override val time: Instant) : RouteTime
    data class ArriveBy(override val time: Instant) : RouteTime
}

data class PlanRequest(
    val origin: Location,
    val destination: Location,
    val time: RouteTime,
    val via: List<ViaLocation> = emptyList(),
    // null = no filter (all modes); a non-empty set restricts routing to those. WALK/UNKNOWN aren't transit
    // modes and drop out. Empty and null both mean "no filter" — never emptySet-as-all.
    val allowedTransitModes: Set<TransitMode>? = null,
    val maxTransfers: Int? = null,
    // Required by the API, which checks it against the environment's search-window limit; sent as given.
    val searchWindow: Duration = 1.hours,
    // true rides only trips the feed marks wheelchair accessible, boards and alights only at stops it marks
    // accessible (no information counts as not accessible), and walks strongly avoiding steps and ways mapped as
    // not wheelchair accessible.
    val wheelchairAccessible: Boolean = false,
    // null plans on the timetable alone.
    val reliability: Reliability? = null,
    // The modes routing must not ride; every other mode stays usable, including one the API adds later. null and
    // empty both mean "no filter"; WALK/UNKNOWN drop out. An alternative to allowedTransitModes: both non-empty is
    // BadRequest for modes.transit without a request.
    val excludedTransitModes: Set<TransitMode>? = null,
    // null keeps every one of the environment's routing defaults.
    val preferences: RoutePreferences? = null,
    // true leaves out every itinerary without a transit leg. Sent as modes.transitOnly only when true.
    val transitOnly: Boolean = false,
    // The most itineraries a plan() page holds, 1 up to the environment's limit; null = the limit. Sent as `first`
    // on the first page and after a cursor, as `last` before one. Not used by planStream (targetResults).
    val numberOfItineraries: Int? = null,
)

/**
 * Optional routing preferences for [SpiderRouting.plan] and [SpiderRouting.planStream]. Each member left null keeps
 * the environment's default, so `RoutePreferences()` asks for nothing. A value outside its range returns
 * [SpiderError.BadRequest] for the member's contract path (such as `preferences.street.walk.speed`) without a
 * request; the API never clamps one. The API rounds the multipliers and the walking speed to its own steps.
 *
 * [walkSpeed] is the walking speed on flat ground in metres per second, at least 0.1. [walkReluctance] is how much
 * worse walking is than riding for the same time, a multiplier from 0.1 to 100000: above the default it walks less.
 * [boardCost] is a generalized cost added for each boarding and [transferCost] one added for each transfer, each from
 * 0 to 1000000: higher favours fewer rides. [waitReluctance] is how much worse waiting at a stop is than riding for
 * the same time, from 0.1 to 100000: above the default it rather walks on than waits.
 *
 * [transferSlack] is the least time between alighting one vehicle and boarding the next, on top of the walk between
 * the stops; [boardSlack] the least time at the stop before boarding; [alightSlack] the least time needed to
 * alight. Each is from zero to 1 hour.
 *
 * [excludedRoutes] and [excludedAgencies] leave out every trip of those feed-prefixed route or agency ids
 * (`<feedId>:<id>`; a route id as [Leg.routeGtfsId] and [Departure.routeGtfsId] give it). An id the environment's feed
 * doesn't know excludes nothing, and null or empty excludes nothing.
 *
 * [modeReluctance] is how much worse riding each listed mode is than riding for the same time, a multiplier from 0.1
 * to 100000: above 1 avoids the mode, below 1 favours it, and a mode not listed keeps 1. It restricts no mode, and a
 * mode in [PlanRequest.excludedTransitModes] stays excluded. Without [PlanRequest.allowedTransitModes] it is sent as
 * `modes.transit.costs`, in [TransitMode] order; with them, each allowed mode's reluctance goes on its own
 * `modes.transit.transit[].cost.reluctance`, and a mode that isn't allowed drops out. A value out of range returns
 * [SpiderError.BadRequest] for `modes.transit.costs.reluctance`, or `modes.transit.transit.cost.reluctance` beside
 * allowed modes. [TransitMode.WALK] and [TransitMode.UNKNOWN] aren't transit modes and are ignored, and null or empty
 * sends nothing.
 */
data class RoutePreferences(
    val walkSpeed: Double? = null,
    val walkReluctance: Double? = null,
    val boardCost: Int? = null,
    val transferCost: Int? = null,
    val transferSlack: Duration? = null,
    val waitReluctance: Double? = null,
    val boardSlack: Duration? = null,
    val alightSlack: Duration? = null,
    val excludedRoutes: Set<String>? = null,
    val excludedAgencies: Set<String>? = null,
    val modeReluctance: Map<TransitMode, Double>? = null,
)

/**
 * A delay level from the environment's realtime history of a trip at a stop on the service date's day type: the
 * p50, p70 or p90 of how late it arrives and of how early it departs. Arrivals at a level use the late side and
 * departures the early side; a live trip's level times are predicted from the stops its vehicle has passed. Trip
 * planning ([SpiderRouting.plan]) boards only trips whose level departure the rider makes and allows for the level
 * at each leg's arrival. [SpiderRouting.departures] and [SpiderRouting.trip] give their typical delays and level
 * times at it. Leaving it null means the timetable alone, on every operation.
 */
enum class Reliability {
    /** The typical (median) delay. */
    STANDARD,

    /** The delay 70% of trips stay within. */
    SAFE,

    /** The delay 90% of trips stay within. */
    VERY_SAFE,
}

data class Route(
    val request: PlanRequest,
    val edges: ImmutableList<RouteEdge>,
    val pageInfo: RoutePageInfo,
    val routingErrors: ImmutableList<RoutingError>,
    val searchDateTime: String,
)

data class RouteEdge(
    @Deprecated("Always \"NoCursor\"; page with Route.pageInfo.")
    val cursor: String,
    val itinerary: Itinerary,
)

@Serializable
data class Itinerary(
    val start: String,
    val end: String,
    val durationSeconds: Long,
    val waitingTimeSeconds: Long,
    val numberOfTransfers: Int,
    @Deprecated("Always null.")
    val accessibilityScore: Double? = null,
    @Serializable(with = LegListSerializer::class)
    val legs: ImmutableList<Leg>,
) {
    val stableKey by lazy {
        val legs = legs.joinToString("|") { leg ->
            "${leg.mode}:${leg.tripGtfsId.orEmpty()}:${leg.startScheduled}:${leg.endScheduled}"
        }
        "$start/$end/$legs"
    }
    fun isSameTripAs(other: Itinerary?): Boolean =
        other != null && stableKey == other.stableKey
}

/**
 * One leg of an [Itinerary]. [routeColor] and [routeTextColor] are the route's GTFS colours as raw hex without
 * `#` (e.g. `FF0000`), as the feed gives them. The platform codes and zone ids come from the boarding (`from`)
 * and alighting (`to`) stops; all display fields are null when the feed doesn't provide them.
 *
 * [realtimeState] is the realtime state of the leg's trip; [RealtimeState.SCHEDULED] on a walk.
 *
 * [typicalArrivalDelay] is the delay planning applied to this leg's arrival at the request's [Reliability], and
 * [typicalDepartureDelay] the departure's, never positive (an earlier departure); both null without one, for a
 * trip with live realtime, or when the trip has no history.
 *
 * [typicalStartArrivalDelay] is the trip's arrival delay at the boarding (`from`) stop at the request's
 * [Reliability]: the same history as [typicalArrivalDelay], taken at the boarding stop, and equal to
 * [SpiderRouting.trip]'s [TripStop.typicalArrivalDelay] for that stop at that level. It moves none of the leg's
 * times; never negative. Null without a [Reliability], for a trip with live realtime (a canceled one included),
 * when the trip has no history, and on a walk.
 *
 * [startLevel] and [endLevel] are the leg's times at the request's [Reliability], [startLevelDelay] and
 * [endLevelDelay] their difference from the schedule: on the start, the time to be at the stop by; on the end, the
 * arrival. Null without a [Reliability], on a walk, and for a live trip without a level prediction at that stop.
 *
 * [interlineWithPreviousLeg] is true when the rider stays on the
 * same vehicle from the previous leg as it carries on as another trip, often under another line number; that
 * change isn't counted in [Itinerary.numberOfTransfers].
 *
 * [fromStopPosition] and [toStopPosition] are the boarding and alighting stops' positions in the leg's trip: the
 * [TripStop] of [SpiderRouting.trip] for [tripGtfsId] and [serviceDate] with the same [TripStop.stopPosition] is
 * that stop. Null on a walk.
 *
 * [pickupType] is how the rider boards at the `from` stop and [dropoffType] how they alight at the `to` stop;
 * [PickupDropoffType.COORDINATE_WITH_DRIVER] is a stop on request. [PickupDropoffType.SCHEDULED] on a walk and
 * where the rider stays on board across an interline.
 *
 * [vehicle] is the vehicle running the leg's trip run, as the realtime trip update names it; null on a walk and
 * until a vehicle is matched to the run.
 *
 * [geometry] is the leg's path. On a leg with [interlineWithPreviousLeg] it starts where the previous leg's ended:
 * the path the vehicle drives from the previous trip's last stop to this trip's first
 * ([TripContinuation.handOffGeometry]) comes first, and [distanceMeters] includes it.
 *
 * [fromParentStation] and [toParentStation] are the stations the boarding and alighting stops belong to; null for a
 * stop without one and where the leg ends at no stop, such as a coordinate.
 */
@Serializable
data class Leg(
    val mode: TransitMode,
    val startScheduled: String,
    val endScheduled: String,
    val startEstimated: String? = null,
    val endEstimated: String? = null,
    val startDelay: Duration? = null,
    val endDelay: Duration? = null,
    val startLevel: String? = null,
    val endLevel: String? = null,
    val startLevelDelay: Duration? = null,
    val endLevelDelay: Duration? = null,
    val isRealtime: Boolean = false,
    val realtimeState: RealtimeState,
    val serviceDate: String? = null,
    val fromName: String,
    val toName: String,
    val fromGtfsId: String? = null,
    val toGtfsId: String? = null,
    val routeShortName: String?,
    val routeLongName: String?,
    val headsign: String?,
    val distanceMeters: Double,
    val durationSeconds: Long,
    val tripGtfsId: String?,
    val bikesAllowed: BikesAllowed? = null,
    @Deprecated("Always null.")
    val accessibilityScore: Double? = null,
    val fromWheelchair: WheelchairBoarding? = null,
    val toWheelchair: WheelchairBoarding? = null,
    @Serializable(with = LatLonListSerializer::class)
    val geometry: ImmutableList<LatLon> = persistentListOf(),
    val routeGtfsId: String? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val fromPlatformCode: String? = null,
    val toPlatformCode: String? = null,
    val fromZoneId: String? = null,
    val toZoneId: String? = null,
    val typicalArrivalDelay: Duration? = null,
    val typicalDepartureDelay: Duration? = null,
    val typicalStartArrivalDelay: Duration? = null,
    val interlineWithPreviousLeg: Boolean = false,
    val fromStopPosition: Int? = null,
    val toStopPosition: Int? = null,
    val pickupType: PickupDropoffType = PickupDropoffType.SCHEDULED,
    val dropoffType: PickupDropoffType = PickupDropoffType.SCHEDULED,
    val vehicle: TripVehicle? = null,
    val fromParentStation: ParentStation? = null,
    val toParentStation: ParentStation? = null,
)

/**
 * The station a stop belongs to (GTFS `parent_station`). [gtfsId] is a station id, feed-prefixed, that
 * [Location.Stop] and [SpiderRouting.departures] accept for the whole station.
 */
@Serializable
data class ParentStation(val gtfsId: String, val name: String)

@Serializable
data class LatLon(val lat: Double, val lon: Double)

private object LegListSerializer : ImmutableListSerializer<Leg>(Leg.serializer())
private object LatLonListSerializer : ImmutableListSerializer<LatLon>(LatLon.serializer())

data class RoutePageInfo(
    val startCursor: String?,
    val endCursor: String?,
    val hasNextPage: Boolean,
    val hasPreviousPage: Boolean,
    val searchWindowUsed: String?,
)

/**
 * Why routing declined the plan or kept no transit itinerary in the window: an outcome of the search, not a
 * failed call. [inputField] is the input the [code] refers to, null when it names none; each [RoutingErrorCode]
 * says which.
 */
data class RoutingError(
    val code: RoutingErrorCode,
    val description: String,
    val inputField: InputField?,
)

/**
 * [SpiderRouting.stopDepartures]: the stop or station [gtfsId] asked for, with its [departures]. [wheelchairBoarding]
 * is the stop's, null for a station and when the feed has no information. [parentStation] is the station a stop
 * belongs to; null for a station's departures and for a stop without one.
 */
data class StopDepartures(
    val gtfsId: String,
    val name: String,
    val wheelchairBoarding: WheelchairBoarding?,
    val parentStation: ParentStation?,
    val departures: ImmutableList<Departure>,
)

/**
 * One row of a departures board. [serviceDate] is the GTFS service date the trip runs on ("YYYY-MM-DD"),
 * which for a night departure after midnight is the previous day; pass it with [tripGtfsId] to
 * [SpiderRouting.trip] and [SpiderRealtime.delays].
 *
 * [stopGtfsId] and [platformCode] are the stop the vehicle departs from (on a station's board, the
 * platform). [routeColor] and [routeTextColor] are raw GTFS hex without `#` (e.g. `FF0000`), as the feed
 * gives them. The display fields are null when the feed doesn't provide them.
 *
 * [typicalArrivalDelay] and [typicalDepartureDelay] are this trip's arrival and departure delays at this stop at the
 * requested [Reliability], from the environment's realtime history; the departure delay is never positive (an
 * earlier departure). Null when no reliability is passed, the trip has live realtime, or there is no history.
 *
 * [levelArrival] and [levelDeparture] are the trip's predicted arrival and departure here at the requested
 * [Reliability]: from history, or for a live trip from the stops its vehicle has passed. Null when no reliability is
 * passed, the trip is canceled, or a live trip has passed the stop or has no level prediction.
 *
 * [stopPosition] is the departure's position in its trip, as the trip's [TripStop.stopPosition].
 *
 * [pickupType] is how a rider boards here, never [PickupDropoffType.NONE]: the board leaves out departures nobody
 * can board. [dropoffType] is how a rider alights here. [PickupDropoffType.COORDINATE_WITH_DRIVER] is a stop on
 * request.
 *
 * [vehicle] is the vehicle running the departure's trip run, as the realtime trip update names it; null until a
 * vehicle is matched to the run.
 */
data class Departure(
    val scheduledTime: Instant,
    val realtimeTime: Instant,
    val isRealtime: Boolean,
    val realtimeState: RealtimeState,
    val headsign: String?,
    val tripGtfsId: String,
    val serviceDate: String,
    val routeShortName: String?,
    val routeLongName: String?,
    val mode: TransitMode,
    val routeGtfsId: String,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val stopGtfsId: String,
    val platformCode: String? = null,
    val wheelchairAccessible: WheelchairBoarding? = null,
    val typicalArrivalDelay: Duration? = null,
    val typicalDepartureDelay: Duration? = null,
    val levelArrival: Instant? = null,
    val levelDeparture: Instant? = null,
    val stopPosition: Int? = null,
    val pickupType: PickupDropoffType = PickupDropoffType.SCHEDULED,
    val dropoffType: PickupDropoffType = PickupDropoffType.SCHEDULED,
    val vehicle: TripVehicle? = null,
)

/**
 * One trip on [serviceDate] ("YYYY-MM-DD"), the requested GTFS service date its times are anchored to.
 * [routeColor] and [routeTextColor] are raw GTFS hex without `#` (e.g. `FF0000`), as the feed gives them.
 *
 * [geometry] is the trip's path, from its first stop to its last; empty when the feed has no shapes. It never
 * includes the path the vehicle drives to or from another trip ([TripContinuation.handOffGeometry]).
 *
 * [vehicle] is the vehicle running the trip run, as the realtime trip update names it; null until a vehicle is
 * matched to the run.
 *
 * [continuesAs] is the trip the same vehicle runs next, on which a rider stays on board: a plan that rides this trip
 * to its last stop and on carries on with it in a [Leg] with [Leg.interlineWithPreviousLeg]. It is the next trip of
 * this trip's block (`block_id`) on the same service day that starts at this trip's last stop or at one close by, no
 * earlier than this trip arrives there, or the trip `transfers.txt` names as a stay-seated transfer
 * (`transfer_type` 4); `transfer_type` 5 rules one out. Null for the last trip of a block, when the next trip starts
 * elsewhere or too early, for a frequency-based trip, when this trip or the next is canceled, and on a date this trip
 * does not run.
 *
 * [continuesFrom] is the trip the same vehicle runs right before this one, on which a rider stays on board into this
 * trip: the trip whose [continuesAs] is this one. Null for the first trip of a block, when this trip starts elsewhere
 * than where the previous one ends or before it arrives there, for a frequency-based trip, when this trip or the
 * previous one is canceled, and on a date this trip does not run.
 */
data class TripDetails(
    val gtfsId: String,
    val serviceDate: String,
    val routeShortName: String?,
    val routeLongName: String?,
    val mode: TransitMode,
    val headsign: String?,
    val directionId: String?,
    val bikesAllowed: BikesAllowed? = null,
    val stops: ImmutableList<TripStop>,
    val geometry: ImmutableList<LatLon> = persistentListOf(),
    val routeGtfsId: String,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val wheelchairAccessible: WheelchairBoarding? = null,
    val vehicle: TripVehicle? = null,
    val continuesAs: TripContinuation? = null,
    val continuesFrom: TripContinuation? = null,
)

/**
 * A trip the same vehicle runs right after ([TripDetails.continuesAs]) or right before ([TripDetails.continuesFrom])
 * a [TripDetails] trip, on which a rider stays on board. [SpiderRouting.trip] answers its stops and times when called
 * with [gtfsId] and [serviceDate] ("YYYY-MM-DD"); a vehicle's day can run past midnight, so [serviceDate] can differ
 * from the answered trip's. [routeColor] and [routeTextColor] are raw GTFS hex without `#`; the display fields are
 * null when the feed doesn't provide them.
 *
 * [handOffGeometry] is the path the vehicle drives between the two trips, from the earlier trip's last stop to the
 * later trip's first: the same path seen from either trip. Neither [TripDetails.geometry] includes it, so no
 * [TripStop.geometryIndex] moves: a rider who gets off at the last stop, or on at the first, never rides it. A plan's
 * [Leg] with [Leg.interlineWithPreviousLeg] starts with it. Empty when the two lines meet at one place, and when the
 * path isn't known.
 */
data class TripContinuation(
    val gtfsId: String,
    val serviceDate: String,
    val routeGtfsId: String,
    val routeShortName: String?,
    val routeLongName: String?,
    val mode: TransitMode,
    val routeColor: String?,
    val routeTextColor: String?,
    val headsign: String?,
    val handOffGeometry: ImmutableList<LatLon> = persistentListOf(),
)

/**
 * [SpiderRouting.estimatedDelays]: the delay history at one stop of a trip run at each [Reliability] level
 * ([Reliability.STANDARD], [Reliability.SAFE], [Reliability.VERY_SAFE]).
 */
data class EstimatedDelays(
    val standard: LevelDelays,
    val safe: LevelDelays,
    val verySafe: LevelDelays,
)

/**
 * The delays at one [Reliability] level: [arrivalDelay] is how late the trip arrives, never negative;
 * [departureDelay] is how early it departs, as an offset from the scheduled departure, never positive, and null
 * when the history has no early side at the stop.
 */
data class LevelDelays(
    val arrivalDelay: Duration,
    val departureDelay: Duration?,
)

/**
 * One stop of a [TripDetails]. [typicalArrivalDelay] and [typicalDepartureDelay] are the trip's arrival and
 * departure delays at this stop at the requested [Reliability], from the environment's realtime history; the
 * departure delay is never positive (an earlier departure). Null when no reliability is passed, the trip has live
 * realtime, or there is no history.
 *
 * [levelArrival] and [levelDeparture] are the trip's predicted arrival and departure here at the requested
 * [Reliability]: from history, or for a live trip from the stops its vehicle has passed. Null when no reliability is
 * passed, the trip is canceled, or a live trip has passed the stop or has no level prediction.
 *
 * [stopPosition] is the stop's position in the trip: increasing along it, not necessarily from 0 or consecutive.
 * A [Leg.fromStopPosition], [Leg.toStopPosition] or [Departure.stopPosition] equal to it names this stop, also on a
 * trip that visits one stop twice. Realtime that adds or removes stops can change it.
 *
 * [geometryIndex] is the index into [TripDetails.geometry] of where the stop sits on the trip's line; null when
 * the trip has no geometry or the stop has no point on it.
 *
 * [pickupType] and [dropoffType] are how a rider boards and alights here; [PickupDropoffType.COORDINATE_WITH_DRIVER]
 * is a stop on request. Null when the stop is canceled: the trip is canceled or realtime skips the stop.
 *
 * [parentStation] is the station the stop belongs to; null for a stop without one.
 */
data class TripStop(
    val gtfsId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val scheduledArrival: Instant,
    val scheduledDeparture: Instant,
    val realtimeArrival: Instant,
    val realtimeDeparture: Instant,
    val isRealtime: Boolean,
    val wheelchairBoarding: WheelchairBoarding? = null,
    val platformCode: String? = null,
    val zoneId: String? = null,
    val typicalArrivalDelay: Duration? = null,
    val typicalDepartureDelay: Duration? = null,
    val levelArrival: Instant? = null,
    val levelDeparture: Instant? = null,
    val stopPosition: Int? = null,
    val geometryIndex: Int? = null,
    val pickupType: PickupDropoffType? = null,
    val dropoffType: PickupDropoffType? = null,
    val parentStation: ParentStation? = null,
)
