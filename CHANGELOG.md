# Changelog

All notable changes to this project are documented here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions track the Spider API contract:
the `major.minor` mirror the contract version and the trailing number is the SDK patch.

## [Unreleased]

## [1.18.0] - Unreleased

Targets Spider API contract 1.18. Additive only.

### Added

- `TripDetails.continuesAs` and `TripDetails.continuesFrom: TripContinuation?` on `trip`: the trip the same vehicle
  runs right after or right before the answered one, on which a rider stays on board (the trip a leg with
  `interlineWithPreviousLeg` rides). Null at a block's end, when the trips don't meet, for a frequency-based trip,
  when either trip is canceled, and on a date the trip doesn't run.
- `TripContinuation(gtfsId, serviceDate, routeGtfsId, routeShortName, routeLongName, mode, routeColor,
  routeTextColor, headsign, handOffGeometry)`: `trip` answers it with its `gtfsId` and `serviceDate`, which can be
  the next day after midnight. `handOffGeometry` is the path the vehicle drives between the two trips, decoded;
  empty when the lines meet at one place or the path isn't known.

### Changed

- `TripDetails.geometry` never includes the path to or from another trip. On a leg with `interlineWithPreviousLeg`,
  `Leg.geometry` starts where the previous leg ended, with the hand-off path first, and `Leg.distanceMeters`
  includes it.

## [1.17.0] - Unreleased

Targets Spider API contract 1.17. Additive only.

### Added

- `StopTimeUpdate.levelDelays: StopLevelDelays?` on `tripUpdates` and `delays`: the stop's arrival and departure at
  each reliability level (`standard`, `safe`, `verySafe`), as seconds from the schedule. They keep a routing
  response's `levelArrival` / `levelDeparture` and `Leg.startLevel` / `Leg.endLevel` current. Present on the stops
  ahead of a run Spider predicts from its vehicle's positions; null on the others.
- `StopLevelDelays` and `StopLevelDelay(arrivalDelay: Int?, departureDelay: Int?)`: a side without a level
  prediction is null.

## [1.16.0] - Unreleased

Targets Spider API contract 1.16. Additive only.

### Added

- `Leg.typicalStartArrivalDelay: Duration?`: the level's percentile of how late the trip arrives at the boarding
  stop, from the same realtime history as `typicalArrivalDelay`, and equal to `trip`'s `typicalArrivalDelay` for
  that stop at that level. It moves none of the leg's times; never negative. Null without `reliability`, for a trip
  with live realtime, without history, and on a walk.

## [1.15.0] - Unreleased

Targets Spider API contract 1.15. Breaking, released as a minor under the contract's `reliability-arrival-departure`
window waiver.

### Added

- `typicalDepartureDelay: Duration?` on `Departure`, `TripStop` and `Leg`: the level's percentile of how early the
  trip departs, from the environment's realtime history; never positive. Null without `reliability`, for a trip
  with live realtime, or without history.
- `levelArrival: Instant?` and `levelDeparture: Instant?` on `Departure` and `TripStop`: the trip's predicted arrival
  and departure at the requested `reliability`. Arrivals take history's late side, departures its early side; a
  live trip's are predicted from the stops its vehicle has passed. Null without `reliability`, on a canceled trip,
  and for a live trip at a passed stop or without a level prediction.
- `Leg.startLevel` / `Leg.endLevel` (`String?`) with `Leg.startLevelDelay` / `Leg.endLevelDelay` (`Duration?`): the
  leg's times at the request's `reliability`, as `startEstimated` / `startDelay` are for realtime. The start is the
  time to be at the stop by, the end the arrival. Null without `reliability`, on a walk, and for a live trip
  without a level prediction there.
- `LevelDelays(arrivalDelay: Duration, departureDelay: Duration?)`: one level of `EstimatedDelays`.

### Changed

- Trip planning with a `reliability` boards only trips whose level departure the rider makes.

### Breaking

- `Departure.typicalDelay` and `TripStop.typicalDelay` are renamed `typicalArrivalDelay`, matching `Leg`.
- `EstimatedDelays.standard`, `safe` and `verySafe` are `LevelDelays`, not `Duration`: the arrival delay (never
  negative) and the departure delay (never positive; null when the history has no early side at the stop).

## [1.14.0] - Unreleased

Targets Spider API contract 1.14.

### Added

- `TripProgress.type: TripProgressType`: `MEASURED` is Spider's latest measurement from the vehicle's positions,
  `ESTIMATED` places the vehicle at `timestamp` on the run's forecast times, so it keeps moving between positions and
  for a run Spider hasn't measured. An estimate starts from `lastMeasured`, never goes back behind it and never passes
  the trip's last stop. `UNKNOWN` is a value this SDK version doesn't recognise. `timestamp` is the measured
  position's time or the time of the estimate; an estimated `fraction` is the share of the hop's forecast time
  elapsed.
- `TripProgress.lastMeasured: TripMeasurement?`: Spider's latest measurement of the run (`stopSequence`, `timestamp`),
  however old; null when Spider has never measured the run. The stops before it carry the times measured there, or
  `NO_DATA`, never a prediction.

### Changed

- `TripUpdate.progress` is now also present between and without measured positions, as an estimate; it is null
  while the run is quiet, before its vehicle reaches its first stop, and for a canceled run.
- `TripProgress` gains the two required constructor parameters `type` and `lastMeasured` (last, no defaults), so
  code constructing it, such as test fakes, must pass them.

## [1.13.0] - Unreleased

Targets Spider API contract 1.13.

### Added

- `TripUpdate.progress: TripProgress? = null`: where the run's vehicle is along the trip, as Spider measures it from
  the vehicle's positions on the trip's path, for drawing the vehicle on the trip. `TripProgress` carries
  `stopSequence` (the stop the vehicle is at or last left, the routing trip's `stopPosition`), `departed` (false at
  that stop, true once it has left it), `fraction` (0 to 1 of the way to the next stop, 0 while not departed, null
  when the path doesn't place both stops) and `timestamp` (the vehicle position it is measured from). The stops it
  has left carry the times measured there, or `NO_DATA`, never a prediction. Null while Spider doesn't track the run.

## [1.12.0] - Unreleased

Targets Spider API contract 1.12.

### Added

- `RoutePreferences` and `preferences: RoutePreferences? = null` on `plan`, `planStream`, `planStreamNext` and
  `planStreamPrevious`, kept on `PlanRequest` so `planNext` / `planPrevious` resend it: the contract's routing
  preferences the SDK didn't expose. `walkSpeed`, `walkReluctance` and `boardCost` are sent under
  `preferences.street.walk`, `transferCost` and `transferSlack` under `preferences.transit.transfer` (beside
  `maximumTransfers` from `maxTransfers`), `waitReluctance` and `boardSlack` under `preferences.transit.board`,
  `alightSlack` under `preferences.transit.alight`, and `excludedRoutes` / `excludedAgencies` (feed-prefixed ids) as
  one `preferences.transit.filters` exclusion. Slacks are `Duration`s, sent as ISO-8601.
- Each member left null keeps the environment's default, and null or empty exclusions exclude nothing, so
  `RoutePreferences()` sends the same body as no preferences. A value outside the contract's fixed range (a walking
  speed under 0.1, a multiplier outside 0.1 to 100000, a cost outside 0 to 1000000, a slack outside zero to 1 hour)
  returns `BadRequest` for its contract path, such as `preferences.transit.board.slack`, without a request.
- It comes last with a null default, so existing callers compile unchanged.
- `transitOnly: Boolean = false` on `plan`, `planStream`, `planStreamNext` and `planStreamPrevious`, kept on
  `PlanRequest` so `planNext` / `planPrevious` resend it: true leaves out every itinerary without a transit leg, such
  as walking the whole way. Sent as `modes.transitOnly` only when true. The contract's `directOnly` stays unexposed.
- `plan(…, numberOfItineraries: Int? = null)`: the most itineraries the page holds, from 1 up to the environment's
  itinerary limit, rejected and never clamped by the API; null means the limit. Kept on `PlanRequest`, and
  `planNext(prev, numberOfItineraries = prev.request.numberOfItineraries)` / `planPrevious(…)` take it too, so a
  page keeps its size unless the caller changes it. Sent as `first` on the first page and after a cursor, as `last`
  before one. `planStream` sizes itself by `targetResults` and doesn't take it.
- `RoutePreferences.modeReluctance: Map<TransitMode, Double>? = null`: how much worse riding each listed mode is
  than riding for the same time, a multiplier from 0.1 to 100000 (above 1 avoids the mode, below 1 favours it). It
  restricts no mode, and a mode in `excludedTransitModes` stays excluded. Without `allowedTransitModes` it is sent as
  `modes.transit.costs`, beside `modes.transit.exclude` when that is set, in `TransitMode` order. With them, each
  allowed mode's reluctance goes on its own `modes.transit.transit[].cost.reluctance` and a mode that isn't allowed
  drops out, since the API refuses `costs` beside an allow-list. Null or empty sends nothing, and `TransitMode.WALK`
  and `TransitMode.UNKNOWN` are ignored. A value out of range returns `BadRequest` for
  `modes.transit.costs.reluctance` (or `modes.transit.transit.cost.reluctance` beside allowed modes) without a
  request. Kept on `PlanRequest` with the other preferences, so `planNext` / `planPrevious` resend it.
- `ParentStation(gtfsId, name)`: the station a stop belongs to, whose `gtfsId` plans from the whole station or asks
  for its departures. `Leg.fromParentStation` / `Leg.toParentStation` (batch and streamed plans) and
  `TripStop.parentStation` carry it, null for a stop without one and where a leg ends at no stop. They come last
  with null defaults.
- `stopDepartures(…)`, with the parameters of `departures(…)`: a `StopDepartures` holding the stop or station's
  `gtfsId`, `name`, `wheelchairBoarding` and `parentStation` (null for a station's departures and for a stop
  without one) beside its `departures`. `departures(…)` keeps its signature and answers, and returns the same rows;
  an id that resolves to no stop or station is `NotFound` in both.

### Removed

- The `iosX64` and `macosX64` targets (Intel Macs and the iOS simulator on them), which Kotlin deprecates and
  Xcode no longer supports. iOS apps depend on `iosArm64` and `iosSimulatorArm64`, macOS apps on `macosArm64`.

## [1.11.0] - Unreleased

Targets Spider API contract 1.11.

### Added

- `TripVehicle`: the vehicle running a trip run, as the feed's realtime trip update names it, with its `id`
  (feed-prefixed, the same string as `LiveVehicle.vehicleId`), `label`, `wheelchairAccessible` (a
  `WheelchairBoarding`, null when there is no information, as on `LiveVehicle`), `airConditioning`, `wifi` and
  `cardPayment`; each null when the feed doesn't say.
- `vehicle: TripVehicle?` on `TripUpdate`, `Leg` (batch and streamed plans), `Departure` and `TripDetails`, so a
  board or an itinerary shows the vehicle's features without a second call. Null when the trip update names no
  vehicle, on a walk leg, and until a vehicle is matched to the run. It comes last with a null default.

## [1.10.0] - Unreleased

Targets Spider API contract 1.10.

### Added

- `departures(…, excludedModes: Set<TransitMode>? = null)`: the board leaves out every departure of those modes.
  The API drops them before it counts `numberOfDepartures`, so the board, and each later one paged by `startTime`,
  still holds up to `numberOfDepartures` departures of the other modes. Sent as `excludeModes`.
- `excludedTransitModes: Set<TransitMode>? = null` on `plan`, `planStream`, `planStreamNext` and
  `planStreamPrevious`, kept on `PlanRequest` so `planNext` / `planPrevious` resend it: the modes routing must not
  ride, with every other mode usable, including one the API adds later. Sent as `modes.transit.exclude`.
  `allowedTransitModes` stays. Passing both, each non-empty, returns `BadRequest` for `modes.transit` without a
  request, as the API answers it.
- In both, null or empty means no filter, and `TransitMode.WALK` and `TransitMode.UNKNOWN` are ignored, as in
  `allowedTransitModes`.
- `realtime.tripUpdates(serviceDate, tripIds)` and `pollTripUpdates`, the successor of `delays`
  (`GET /realtime/v1/trip-updates`): `TripUpdates` holds one `TripUpdate` per trip run, so a frequency-based trip
  has one per live run, told apart by `TripUpdate.startTime`. Look up with `updatesFor(tripId)` (every run) or
  `updateFor(tripId)` (the first run, the one `delays` answers).
- `TripUpdate.modifications` (experimental, as GTFS-RT `TripModifications`): the detours that apply to the run, as
  `TripModification` (replaced span by `StopSelector`, `ReplacementStop`s, propagated delay, alert id, last-modified
  time, and the modified path decoded into `shape`). Empty when none applies.
- `LiveVehicle.startTime` (the run of a frequency-based trip), `LiveVehicle.wheelchairAccessible` (a
  `WheelchairBoarding`: GTFS-RT `WHEELCHAIR_ACCESSIBLE` is `POSSIBLE`, `WHEELCHAIR_INACCESSIBLE` `NOT_POSSIBLE`,
  `UNKNOWN` null), and `LiveVehicle.airConditioning`, `wifi` and `cardPayment`; each null when the feed doesn't
  say. They come last with null defaults.
- `vehicleForTrip(…, startTime: String? = null)` and `pollVehicleForTrip(…, startTime: String? = null)`: the run
  of a frequency-based trip to answer, by its start time.
- `trip(…, startTime: String? = null)` and `estimatedDelays(…, startTime: String? = null)`: the run of a
  frequency-based trip to answer. Null answers the first run, as before.
- In every `startTime` parameter, null or empty sends nothing, and any other value that is not a GTFS time
  (`H:MM:SS` or `HH:MM:SS`, hours up to 99) returns `BadRequest` for `startTime` without a request.

### Deprecated

- `realtime.delays` and `pollDelays`: use `tripUpdates` / `pollTripUpdates`. The API's `GET /realtime/v1/delays` is
  deprecated in contract 1.10 and keeps working until it is retired with notice, not before 2027-05-24.

## [1.9.0] - Unreleased

Targets Spider API contract 1.9.

### Added

- `PickupDropoffType` (`SCHEDULED`, `NONE`, `CALL_AGENCY`, `COORDINATE_WITH_DRIVER`, and `UNKNOWN` for a value this
  SDK version doesn't know), from GTFS `pickup_type` / `drop_off_type`. `COORDINATE_WITH_DRIVER` is a stop on
  request: the rider signals the driver to stop, so an app can mark it "on request"; `CALL_AGENCY` needs a phone
  call to the agency first.
- `Leg.pickupType` and `Leg.dropoffType`: how the rider boards at the leg's `from` stop and alights at its `to`
  stop. `SCHEDULED` on a walk and where the rider stays on board across an interline.
- `Departure.pickupType` and `Departure.dropoffType`: how a rider boards and alights at the departure's stop.
  `pickupType` is never `NONE`; the board leaves out departures nobody can board.
- `TripStop.pickupType` and `TripStop.dropoffType`: how a rider boards and alights at each stop of the trip; null
  when the stop is canceled (the trip is canceled or realtime skips the stop).

## [1.8.0] - Unreleased

Targets Spider API contract 1.8.

### Added

- `PlaceHit.stop`: a `PlaceType.STOP` hit's stop as a `Stop` (gtfsId, name, coordinates, admin, code,
  wheelchairBoarding, modes), the same members stop search returns for it; null for every other type.

### Removed

- `Stop.locationType`: contract 1.8 dropped `locationType` from stop search before launch.

## [1.7.1] - Unreleased

### Removed

- `PlaceType.STREET`: place search no longer returns streets. A query without a house number lists stops,
  municipalities and points of interest; a `"street"` type on the wire maps to `PlaceType.UNKNOWN`.

## [1.7.0] - Unreleased

Targets Spider API contract 1.7.

### Added

- `client.places` (`SpiderPlaces`): `search(query, near, limit)` searches stops, addresses, streets, municipalities
  and points of interest in one query, best first, returning `PlaceHit`s. `limit` defaults to 10 and is 1 to 20; one
  outside that range returns `BadRequest` without a request. With `near: LatLon`, the nearest of equally good
  matches ranks first and each hit carries `distance` in metres. A query with a house number lists individual
  addresses. A `PlaceType.STOP` hit's `id` is the stop id routing takes.
- `PlaceHit(id, type, name, lat, lon, category, admin, distance)` and `PlaceType` (`STOP`, `ADDRESS`, `STREET`,
  `PLACE` for a municipality, `POI`, and `UNKNOWN` for a type this SDK version doesn't know). `admin` carries the
  same `AdminLevel` labels as `Stop.admin`.
- `PlacesConfig`, set through `SpiderClient(...) { places { autoRetry { … } } }`.

## [1.6.0] - Unreleased

Targets Spider API contract 1.6.

### Added

- `SpiderRouting.estimatedDelays(tripId, serviceDate, stopPosition)`: the delay history at one stop of a trip run,
  as `EstimatedDelays(standard, safe, verySafe)`, one `Duration` per `Reliability` level. History only, so live
  realtime never changes it; null when the trip, the stop position or the history is unknown.
- `reliability` on `SpiderRouting.departures` and `SpiderRouting.trip`: the level `typicalDelay` is given at.
- `LiveVehicle.serviceDate`: the service date of the trip run the vehicle is on.

### Breaking

- `typicalDelay` on `Departure` and `TripStop` is null unless `reliability` is passed; it was the median. Omitted
  reliability means the timetable, on every operation.
- `SpiderRouting.trip(tripId, serviceDate, reliability)` requires `serviceDate`; there is no "today" default. Take it
  from `Leg.serviceDate` or `Departure.serviceDate`.
- `SpiderRealtime.vehicles(serviceDate, tripIds)` and `vehicleForTrip(tripId, serviceDate)` require the run's
  `serviceDate` and return only a vehicle on that run; `pollVehicles(serviceDate, tripIds, interval)` and
  `pollVehicleForTrip(tripId, serviceDate, interval)` likewise. A malformed date is `BadRequest` without a request.
- `TripDetails.serviceDate` is non-null: the requested date.

## [1.5.0] - Unreleased

Targets Spider API contract 1.5.

### Added

- `RoutingErrorCode.NO_DIRECT_MODE_CONNECTION`, `NO_TRANSIT_CONNECTION_IN_SEARCH_WINDOW` and `OUTSIDE_BOUNDS`,
  completing OTP 2.10's set of eight. `NO_TRANSIT_CONNECTION_IN_SEARCH_WINDOW` (`InputField.DATE_TIME`): the transit
  search ran but found no transit itinerary leaving inside the search window. `OUTSIDE_BOUNDS` (`FROM` or `TO`): a
  coordinate lies outside the area the router covers. `NO_DIRECT_MODE_CONNECTION`: a direct-only plan found no
  walk. Earlier SDK versions decode them as `UNKNOWN`.

### Changed

- `ViaLocation.Visit` and `ViaLocation.PassThrough` may be mixed in one request, in any order; contract 1.4 answered
  a mix with a 400 `via is invalid`.
- A plan whose search ran but kept no transit itinerary in the window says why in `Route.routingErrors` and
  `PlanStreamEvent.Done.routingErrors`: `NO_TRANSIT_CONNECTION_IN_SEARCH_WINDOW`, or `WALKING_BETTER_THAN_TRANSIT`
  when walking beat every transit itinerary found. It used to come back with no routing error.
- A `Location.Coordinate` with no street near enough to link to is `LOCATION_NOT_FOUND` on `FROM` or `TO`.
- `ViaLocation.PassThrough`: the journey passes a stop on board, alighting there or starting there. A stop where
  the vehicle doesn't let passengers off isn't passed on board, and walking there to board isn't a pass.
- `wheelchairAccessible` rides only trips the feed marks wheelchair accessible, boards and alights only at stops it
  marks accessible (no information counts as not accessible), and walks strongly avoiding steps and ways mapped
  as not wheelchair accessible.
- The router rounds a `Location.Coordinate` to 7 decimals (about 1 cm).
- `Leg.realtimeState` is `RealtimeState.SCHEDULED` on a walk.

## [1.4.1] - Unreleased

### Changed

- `Leg.geometry` and `TripDetails.geometry` decode at precision 1e6, the precision the router encodes them at:
  points land within about 0.1 m instead of 1 m, so a stop's point on the line (`geometryIndex`) is where the
  router cut it. Earlier SDK versions misplace the lines of such a router.

## [1.4.0] - Unreleased

Targets Spider API contract 1.4.

### Added

- `TripStop.stopPosition`, `Departure.stopPosition`, `Leg.fromStopPosition` and `Leg.toStopPosition`: a stop's
  position in its trip. A departure, or a leg's boarding and alighting stop, finds its `TripStop` by an equal
  `stopPosition`, also on a trip that visits one stop twice.
- `TripStop.geometryIndex`: the index into `TripDetails.geometry` of where the stop sits on the trip's line; null
  when the trip has no geometry or the stop has no point on it.

## [1.3.0] - Unreleased

Targets Spider API contract 1.3.

### Breaking

- `SpiderRealtime.delays(serviceDate: String, tripIds: List<String>)` replaces `delays(byServiceDate: Map<…>)` and
  `delays(tripIds, serviceDate)`: one service date per call, `GET /realtime/v1/delays?serviceDate=…&tripIds=…`.
  `pollDelays(serviceDate, tripIds, interval)` likewise.
- `TripDelays` is flat: `serviceDate`, `delays`, `missing`, `freshness`; `delayFor(tripId)`. `ServiceDateDelays`
  is removed.
- Delays validate before any request: no ids is `tripIds is required`, a blank id `tripIds is invalid`, more than
  50 distinct ids `tripIds is out of range`.
- `SpiderError.QueryRetired` and `SpiderErrorCode.QUERY_RETIRED` are removed; an HTTP 410 is `SpiderError.Unknown`.
- `RoutingErrorCode.NO_TRANSIT_CONNECTION_IN_SEARCH_WINDOW` and `OUTSIDE_BOUNDS` are removed.
- Members the contract always sends are non-null:
  - `Route.searchDateTime`; `Itinerary.start`, `end`, `waitingTimeSeconds`.
  - `Leg.mode`, `realtimeState`, `fromName`, `toName`, `distanceMeters`; `Leg.durationSeconds` is a `Long`.
  - `Departure.realtimeTime` (the scheduled time when there is no realtime), `realtimeState`, `tripGtfsId`, `mode`,
    `routeGtfsId`, `stopGtfsId`.
  - `TripDetails.mode`, `routeGtfsId`; `TripStop.lat`, `lon` and its four times.
  - `Stop.lat`, `lon`.
  - `LiveVehicle.tripId`, `latitude`, `longitude`; `TripDelay.tripId`; `ServiceAlert.id`.

### Changed

- Delays ids are sent once each, in ordinal order, so equal calls share one URL and its cached response.
- Realtime ids are feed-prefixed (`<feedId>:<id>`), exactly as routing returns them, and pass through unchanged.
- Every surface reads the one error body `{code, message, field?}`.

## [1.2.0] - Unreleased

Targets Spider API contract 1.2.

**Hard cut:** contract 1.2 serves every customer operation under a versioned path, `/<surface>/v1/<operation>`,
and routing as plain REST. This version speaks only that. SDK 1.1 and earlier call paths contract 1.2 no longer
serves, so none of their calls work against it. The public API is unchanged apart from the deprecations below.

### Changed

- Every call goes to a `/v1` path. Routing: `plan`, `planStream`, `departures` and `trip` POST their JSON request
  to `/routing/v1/plan`, `/routing/v1/plan-stream`, `/routing/v1/departures` and `/routing/v1/trip`. Stop search:
  `POST /stops/v1/search`. Realtime: `GET /realtime/v1/vehicles`, `GET /realtime/v1/vehicles/by-trip/{id}`,
  `POST /realtime/v1/delays` and `GET /realtime/v1/alerts`. `warmup()` keeps `GET /ping`.
- Routing is REST. Each request carries the same members as before. `planNext` / `planPrevious` send the
  original request plus `after` / `before`.
- `planStream` reads the REST stream: `chunk` events, one `pageInfo`, then `done`. It skips event names it does
  not know, so events added later don't break it. A request the API rejects is an HTTP 400 before any event,
  mapped as for `plan`. A stream that ends before its `pageInfo` (the connection dropped) now ends in a terminal
  `PlanStreamEvent.Failure` with `SpiderError.Network`, the error a dropped connection gives `plan`, instead of
  ending without one.
- `ViaLocation.Visit` at a `Location.Coordinate` returns `SpiderError.BadRequest` (field `via`, `via is invalid`)
  without a request; the API never accepted it.
- `ViaLocation.Visit.minimumWaitTime` is 0 to 1 hour (was 24 hours); a wait outside it returns
  `SpiderError.BadRequest` (field `via.visit.minimumWaitTime`, as the API names it) without a request.
- `SpiderError.BadRequest.field` is the request member the API names, as a dot path from the request body root
  (such as `preferences.transit.transfer.maximumTransfers`). It comes from the error body's `field` on every
  surface, else from a message worded `<field> is required|invalid|out of range|not allowed`.
- `SpiderError.QueryRetired` is any HTTP 410: the API part the call uses is retired; upgrade the SDK.
- A plan-limit refusal is read from the error body's `code`, or from its `error` when it has no `code`.
- Every call is safe from the main thread. It decodes and maps its response on `Dispatchers.Default`, as does
  `planStream`, so a UI dispatcher never spends a frame on a large plan.

### Deprecated

- `RouteEdge.cursor`: always `"NoCursor"`. Page with `Route.pageInfo` (`planNext` / `planPrevious`).
- `Itinerary.accessibilityScore` and `Leg.accessibilityScore`: always `null`.

### Removed

- The persisted-query transport and its `persisted_query_rejected` handling.

## [1.1.0] - 2026-10-05

Targets Spider API contract 1.1.

### Added

- **Reliability levels** — `plan`, `planStream`, `planStreamNext` and `planStreamPrevious` take an optional
  `reliability: Reliability?`, kept on `PlanRequest` so `planNext` / `planPrevious` reuse it. When set, the
  router plans each leg's arrival with that trip's typical delay at the stop on the service date's day type,
  from the environment's realtime history: the median at `Reliability.STANDARD`, the 70th percentile at `SAFE`,
  the 90th at `VERY_SAFE`. Boarding keeps the scheduled departure, and a trip with live realtime uses its
  realtime times. Left `null` (the default), the request carries no `reliability` and plans on the timetable.
- `Leg.typicalArrivalDelay` (`Duration?`): the delay applied to the leg's arrival at the request's reliability;
  `null` without one, or when the trip has no history.
- `Leg.interlineWithPreviousLeg`: `true` when the rider stays on the same vehicle from the previous leg as it
  carries on as another trip, often under another line number. That change isn't counted in
  `Itinerary.numberOfTransfers`. `false` on every other leg.
- `Departure.typicalDelay` and `TripStop.typicalDelay` (`Duration?`): the trip's typical (median) delay at the
  stop on the service date's day type; `null` when unknown.

### Changed

- Routing calls use the contract 1.1 persisted queries (new ids for plan, plan-stream, departures and trip).
  The 1.0 queries are deprecated with a sunset date of 2027-07-01; SDK 1.0.x keeps working until they're
  retired.

## [1.0.0] - 2026-10-01

Targets Spider API contract 1.0. The first stable release.

**Stability:** the public API follows [semantic versioning](https://semver.org). Patch and minor
releases don't break code that compiles against the SDK; a breaking change needs a new major.
Removals of server-side operations follow the contract's deprecation window: a deprecated operation
keeps working for at least 6 months after its deprecation is announced, and is removed only in a new
major version.

### Added

- **Connection pre-warm** — `SpiderClient.warmup()` opens the TLS connection to the per-env API host
  ahead of the first real call. Cold connection setup (radio wake, DNS, TCP, TLS) is ~0.6s on mobile and
  otherwise lands on the first trip-planning call. `warmup()` issues one keyless `GET /ping` through the
  routing surface's own connection pool (the pool `plan`/`planStream` reuse), returns the measured elapsed
  `Duration`, and is best-effort — it never throws, and a `404` (before the gateway `/ping` route ships)
  still warms the connection. Recommended at app start and on return-to-foreground; safe to fire-and-forget.
- **Streaming trip planning** — `SpiderRouting.planStream(...)` streams itineraries over Server-Sent
  Events (the `plan-stream` route) as the router sweeps the search window, emitting a `Flow` of
  `PlanStreamEvent` — `Result(itineraries)` as batches finalize, a terminal `Done(pageInfo, routingErrors)`
  carrying the continuation cursors and any routing errors (shaped as in `plan`, empty when none), or a
  terminal `Failure(error)` (delivered as an event, not thrown). Built on Ktor's client `SSE` plugin.
  `targetResults` (how many itineraries the sweep aims for) and `maxWindow` (how far it may search, at least
  2 hours) are required, with no SDK default. `planStream` is the initial call;
  `planStreamNext(..., after = Done.pageInfo.endCursor)` and
  `planStreamPrevious(..., before = Done.pageInfo.startCursor)` continue it (each repeats the full parameter
  list, so `targetResults` / `maxWindow` can vary per continuation).
- Realtime **delays** on streamed itineraries: each `Result`'s legs carry the same estimated times and
  delay fields (`startDelay` / `endDelay` / `isRealtime` / `realtimeState`) as the one-shot `plan`.
- `Departure.serviceDate` and `TripDetails.serviceDate`: the GTFS service date (`YYYY-MM-DD`) the trip runs
  on. A departure after midnight on a night line belongs to the previous day's service; pass this value to
  `trip()` and `delays` so they look up the right day. A malformed date passed to either returns
  `SpiderError.BadRequest` (field `serviceDate`) without sending a request.
- `TransitMode.CABLE_CAR`, `GONDOLA`, `FUNICULAR` and `SNOW_AND_ICE`. These modes used to map to `UNKNOWN`.
- `SpiderError.QueryRetired` (`SpiderErrorCode.QUERY_RETIRED`, wire name `query_retired`): the persisted query
  a call sends is retired and the API no longer serves it (HTTP 410). It reports the query's state; it is not
  an `Unauthorized`.
- Plan-limit errors, one per state:
  - `SpiderError.PlanningLimitReached` (`SpiderErrorCode.PLANNING_LIMIT_REACHED`, wire name
    `planning_limit_reached`): the project has reached the trip-planning limit its plan includes, so only `plan`
    and `planStream` are refused. Departures, trips, stop search and realtime still answer.
  - `SpiderError.AgreementInactive` (`SpiderErrorCode.AGREEMENT_INACTIVE`, wire name `agreement_inactive`): the
    project has no active agreement, so every call made with the key is refused.

  The body's `error` code decides, whatever the HTTP status; a 403 without one of these codes stays
  `Unauthorized`. On `vehicleForTrip`, a 404 carrying one of these codes is that error, not "no vehicle".
  `message` is the body's message, or `trip planning limit reached` / `agreement is not active` when the body has
  none; `httpStatus` and `serverCode` are carried as for other errors. A `planStream` refused this way ends in
  `Failure` with that error.
- `Stop.modes`: the modes of the routes serving a stop, as `TransitMode` (an unrecognised mode is `UNKNOWN`),
  and a `modes` filter on stop search (`search { modes = setOf(TransitMode.TRAM) }`) matching stops served by
  any of the given modes (`UNKNOWN` is ignored). `Stop.code` (GTFS `stop_code`) and `Stop.locationType`
  (GTFS `location_type`), and `Stop.wheelchairBoarding` is now filled in from the stop's GTFS value.
- Display fields, null when the feed doesn't provide them. Colours are raw GTFS hex without `#` (e.g. `FF0000`):
  - `Leg.routeGtfsId`, `routeColor`, `routeTextColor`, `fromPlatformCode`, `toPlatformCode`, `fromZoneId`,
    `toZoneId`
  - `Departure.routeGtfsId`, `routeColor`, `routeTextColor`, `stopGtfsId`, `platformCode`,
    `wheelchairAccessible`
  - `TripDetails.routeGtfsId`, `routeColor`, `routeTextColor`, `wheelchairAccessible`
  - `TripStop.platformCode`, `zoneId`
- `WheelchairBoarding.UNKNOWN` and `BikesAllowed.UNKNOWN` for a value this SDK version doesn't recognise. No
  information (`NO_INFORMATION`) stays `null`.
- Client-side checks of the fixed platform limits. Each returns `SpiderError.BadRequest` naming only the field,
  without sending a request: stream `maxWindow` under 2 hours, departures `timeRange` not above zero or over
  24 hours, more than 50 realtime `tripIds` (counted across all service dates; none returns an empty result
  without a request), stop search `limit` outside 1–50, and a via location with no or more than 10 stop ids or
  a `minimumWaitTime` outside 0–24 hours. Limits the environment sets (search window, result count, departures
  count, via count) are checked by the API, which returns the same `BadRequest`.
- A `planStream` the gateway rejects before streaming (a JSON `BAD_REQUEST` body instead of an event stream)
  ends in `Failure(SpiderError.BadRequest)` with the field, like `plan`.
- An HTTP 400 from any surface is `SpiderError.BadRequest`; when its message reads `<field> is out of range`,
  `<field> is required` or `<field> is invalid`, `field` is set to that field.

### Changed

- **Typed routing enums** (breaking). `Leg.realtimeState` and `Departure.realtimeState` are `RealtimeState`,
  and `RoutingError.code` / `RoutingError.inputField` are `RoutingErrorCode` / `InputField`, instead of
  `String`. The enums are open: a value the API adds later maps to `UNKNOWN`, and a minor release may add
  entries, so keep an `else` branch when matching on them.
- **Enum constants are `SCREAMING_SNAKE_CASE`** (breaking): `WheelchairBoarding.POSSIBLE` / `NOT_POSSIBLE`,
  `BikesAllowed.ALLOWED` / `NOT_ALLOWED`, and `SpiderLogLevel.NONE` / `ERROR` / `INFO` / `HEADERS` / `BODY`
  (were `Possible`, `NotPossible`, `Allowed`, `NotAllowed`, `None`, `Error`, `Info`, `Headers`, `Body`).
  Rename the references. A serialized `Itinerary` or `Leg` now carries the new names.
- **`planStream`, `planStreamNext` and `planStreamPrevious` require `targetResults` and `maxWindow`**
  (breaking). Pass both, e.g. `targetResults = 5, maxWindow = 2.hours`.
- `departures` always sends `numberOfDepartures` (default 30) and `timeRange` (default 24 hours); a
  `timeRange` out of range is rejected instead of clamped.
- Stop search always sends `limit`. `StopRequest.limit` and the `limit` of `near` / `within` are an `Int`
  defaulting to 20 (was nullable, unset by default).
- An unknown persisted-query id (gateway `403 persisted_query_rejected`) is `SpiderError.Unauthorized` with
  that `serverCode`, and its message is the gateway's.
- A stop search's free text also matches the stop's code, town and district (server-side).
- `plan` sends `searchWindow` as given (ISO-8601, e.g. `PT1H`) and the API checks it; a window under a minute
  is no longer widened to one minute.
- A malformed `serviceDate` reads `serviceDate is invalid`, naming only the field.
- **Realtime `delays` now resolves per trip instance** (breaking). A GTFS-RT delay is bound to a
  `(tripId, serviceDate)` instance, so `SpiderRealtime.delays` takes the service date each trip runs on —
  `delays(byServiceDate: Map<String, List<String>>)` (or `delays(tripIds, serviceDate)` for a single day) —
  and returns `TripDelays.groups: List<ServiceDateDelays>`, looked up per instance via
  `delayFor(tripId, serviceDate)`. `serviceDate` is the GTFS service date `YYYY-MM-DD`, taken from the plan
  leg or departure (not the departure clock time — GTFS times can exceed 24:00). `pollDelays` mirrors the new
  signatures. The old flat `delays(tripIds)` is removed. Fixes cross-service-day delay bleed and the
  midnight-overlap ambiguity.

### Removed

- The contract-version check and `SpiderContractMismatchError`. The SDK still sends
  `x-spider-contract-version` on every request, but never fails a call over the version the API declares:
  an older SDK keeps working until a query it uses is retired (then `SpiderError.QueryRetired`).

### Fixed

- `departures()` no longer drops rows whose headsign equals the stop name. Those were real departures
  (for example a line heading to another stand of the same station), and dropping them made boards come back
  shorter than requested. The API now leaves out a trip's final stop itself.
- `autoRetry` now times retries the same way as the other SDKs. On a retried `429` or `5xx`, a
  `Retry-After` in seconds (fractions allowed) replaces the backoff. Otherwise it waits 1s, 2s, 4s… up to
  10s. Either delay gets up to 25 % jitter.
- `maxTransfers` now maps to the router's boarding count (`maximumTransfers = transfers + 1`). The
  router indexes legs with leg 0 as the initial access (walk, or nothing), so passing the caller's
  transfer count verbatim made `maxTransfers` 0 and 1 behave identically. Now `0` means direct,
  `1` allows one transfer, and so on.

## [0.1.0] - 2026-08-22

Initial public pre-release; targets Spider API contract 0.1.

### Covered surfaces

- **Trip planning** — multi-leg journeys via `planConnection`.
- **Stop departures** — upcoming departures for a stop, combining static schedule and realtime delays.
- **Single-trip lookup** — the stops and times of one trip.
- **Stop search** — text/autocomplete and geographic (nearest / bounding-box / radius) stop queries.
- **Realtime** — live vehicle positions, delays, and service alerts.
