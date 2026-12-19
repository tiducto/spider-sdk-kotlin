package eu.tiducto.spider.client

import eu.tiducto.spider.client.FakeGateway.Companion.json
import eu.tiducto.spider.client.FakeGateway.Reply
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** Stop search and realtime end to end against [FakeGateway]: request defaults, limit checks, mapping. */
class StopsRealtimeHttpTest {

    private val gateway = FakeGateway()
    private val stops = SpiderStops(gateway.baseUrl, "test-key")
    private val realtime = SpiderRealtime(gateway.baseUrl, "test-key")

    @AfterTest
    fun stop() = gateway.close()

    private fun assertOutOfRange(field: String, result: SpiderResult<*>) {
        val error = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(result).error)
        assertEquals(field, error.field)
        assertEquals("$field is out of range", error.message)
    }

    private fun assertBadRequest(message: String, result: SpiderResult<*>) {
        val error = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(result).error)
        assertEquals("tripIds", error.field)
        assertEquals(message, error.message)
    }

    @Test
    fun `stop search sends limit 20 by default and filters by the known modes`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/stops/v1/search" to json(
                """
                {"hits":[
                  {"gtfsId":"1:U1","name":"Náměstí Svobody","code":"NS","wheelchairBoarding":1,
                   "modes":["TRAM","FUNICULAR","HOVERCRAFT"],"lat":49.19,"lon":16.61},
                  {"gtfsId":"1:U2","name":"Náměstí Míru","wheelchairBoarding":0,"lat":49.2,"lon":16.59},
                  {"gtfsId":"1:U3","name":"Náměstí Republiky","wheelchairBoarding":7,"lat":49.21,"lon":16.6}
                ],"query":"Náměstí"}
                """.trimIndent(),
            ),
        )

        val (full, bare, odd) = assertIs<SpiderResult.Success<List<Stop>>>(
            stops.search {
                filter { name eq "Náměstí" }
                modes = setOf(TransitMode.TRAM, TransitMode.UNKNOWN, TransitMode.BUS)
            },
        ).data

        val body = gateway.body()
        assertEquals(20, body.getValue("limit").jsonPrimitive.int)
        assertEquals("""modes IN ["TRAM", "BUS"]""", body.getValue("filter").jsonPrimitive.content)
        assertEquals(listOf(TransitMode.TRAM, TransitMode.FUNICULAR, TransitMode.UNKNOWN), full.modes)
        assertEquals(WheelchairBoarding.POSSIBLE, full.wheelchairBoarding)
        assertEquals("NS", full.code)
        assertEquals(emptyList(), bare.modes)
        assertEquals(null, bare.wheelchairBoarding)
        assertEquals(null, bare.code)
        assertEquals(WheelchairBoarding.UNKNOWN, odd.wheelchairBoarding)
    }

    @Test
    fun `a modes filter of only UNKNOWN adds no filter`() = runBlocking<Unit> {
        gateway.replies = mapOf("/stops/v1/search" to json("""{"hits":[],"query":""}"""))

        stops.search { modes = setOf(TransitMode.UNKNOWN) }

        assertEquals(null, gateway.body()["filter"])
    }

    // Each surface words its 400 as "<field> is out of range|required|invalid": stops as a JSON message,
    // realtime as plain text.
    @Test
    fun `an HTTP 400 is a BadRequest carrying the field its message names`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/stops/v1/search" to Reply(400, "application/json", """{"error":"bad_request","message":"limit is required"}"""),
            "/realtime/v1/vehicles" to Reply(400, "text/plain", "tripIds is out of range\n"),
        )

        val stopsError = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(stops.near(49.19, 16.61)).error)
        val realtimeError = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(realtime.vehicles("2026-09-28", listOf("1:T"))).error)

        assertEquals("limit", stopsError.field)
        assertEquals("limit is required", stopsError.message)
        assertEquals(400, stopsError.httpStatus)
        assertEquals("tripIds", realtimeError.field)
        assertEquals("tripIds is out of range", realtimeError.message)
        assertEquals(400, realtimeError.httpStatus)
    }

    @Test
    fun `an HTTP 400 field in the body names the field on stop search and realtime`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/stops/v1/search" to Reply(400, "application/json", """{"code":"bad_request","message":"q is invalid","field":"q"}"""),
            "/realtime/v1/trip-updates" to Reply(
                400,
                "application/json",
                """{"code":"bad_request","message":"serviceDate is out of range","field":"serviceDate"}""",
            ),
        )

        val stopsError = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(stops.near(49.19, 16.61)).error)
        val realtimeError = assertIs<SpiderError.BadRequest>(
            assertIs<SpiderResult.Error>(realtime.tripUpdates("2026-10-07", listOf("1:T"))).error,
        )

        assertEquals("q", stopsError.field)
        assertEquals("serviceDate", realtimeError.field)
        assertEquals("serviceDate is out of range", realtimeError.message)
    }

    @Test
    fun `an HTTP 400 in another wording is a BadRequest without a field`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/stops/v1/search" to Reply(
                400,
                "application/json",
                """{"message":"Attribute `name` is not filterable.","code":"invalid_search_filter","type":"invalid_request"}""",
            ),
        )

        val error = assertIs<SpiderError.BadRequest>(assertIs<SpiderResult.Error>(stops.near(49.19, 16.61)).error)

        assertEquals(null, error.field)
        assertEquals("Attribute `name` is not filterable.", error.message)
    }

    @Test
    fun `plan limit codes map on stop search and realtime whatever the status`() = runBlocking<Unit> {
        val planningLimit = """{"error":"planning_limit_reached","message":"trip planning limit reached"}"""
        val agreementInactive = """{"error":"agreement_inactive","message":"agreement is not active"}"""
        val cases = listOf(
            Triple(Reply(403, "application/json", agreementInactive), SpiderErrorCode.AGREEMENT_INACTIVE, "agreement is not active"),
            Triple(Reply(400, "application/json", agreementInactive), SpiderErrorCode.AGREEMENT_INACTIVE, "agreement is not active"),
            Triple(Reply(403, "application/json", planningLimit), SpiderErrorCode.PLANNING_LIMIT_REACHED, "trip planning limit reached"),
        )
        for ((reply, code, message) in cases) {
            gateway.replies = mapOf("/stops/v1/search" to reply, "/realtime/v1/vehicles" to reply, "/realtime/v1/alerts" to reply)

            val errors = listOf(
                assertIs<SpiderResult.Error>(stops.search { filter { name eq "Náměstí" } }).error,
                assertIs<SpiderResult.Error>(realtime.vehicles("2026-09-28", listOf("1:T"))).error,
                assertIs<SpiderResult.Error>(realtime.alerts()).error,
            )

            for (error in errors) {
                assertEquals(code, error.code)
                assertEquals(code.wireName, error.serverCode)
                assertEquals(message, error.message)
                assertEquals(reply.status, error.httpStatus)
            }
        }
    }

    @Test
    fun `a plan limit code on a 404 for a trip vehicle is that error`() = runBlocking<Unit> {
        val cases = listOf(
            """{"error":"planning_limit_reached","message":"trip planning limit reached"}""" to SpiderErrorCode.PLANNING_LIMIT_REACHED,
            """{"error":"agreement_inactive","message":"agreement is not active"}""" to SpiderErrorCode.AGREEMENT_INACTIVE,
        )
        for ((body, code) in cases) {
            gateway.replies = mapOf("/realtime/v1/vehicles/by-trip/T1" to Reply(404, "application/json", body))

            val error = assertIs<SpiderResult.Error>(realtime.vehicleForTrip("T1", "2026-09-28")).error

            assertEquals(code, error.code)
            assertEquals(code.wireName, error.serverCode)
            assertEquals(404, error.httpStatus)
        }
    }

    @Test
    fun `a plain 404 for a trip vehicle is still no vehicle`() = runBlocking<Unit> {
        for (reply in listOf(
            Reply(404, "application/json", "{}"),
            Reply(404, "application/json", """{"error":"not_found","message":"no vehicle for trip"}"""),
            Reply(404, "text/plain", ""),
        )) {
            gateway.replies = mapOf("/realtime/v1/vehicles/by-trip/T1" to reply)

            val update = assertIs<SpiderResult.Success<LiveVehicleUpdate>>(realtime.vehicleForTrip("T1", "2026-09-28")).data

            assertEquals(null, update.vehicle)
        }
    }

    @Test
    fun `a plan limit refusal without a message reads the fixed wording on stop search and realtime`() = runBlocking<Unit> {
        for (message in listOf(null, "", "   ")) {
            val extra = message?.let { ""","message":"$it"""" }.orEmpty()
            for ((code, wording) in listOf(
                "agreement_inactive" to "agreement is not active",
                "planning_limit_reached" to "trip planning limit reached",
            )) {
                val reply = Reply(403, "application/json", """{"error":"$code"$extra}""")
                gateway.replies = mapOf(
                    "/stops/v1/search" to reply,
                    "/realtime/v1/alerts" to reply,
                    "/realtime/v1/vehicles/by-trip/T1" to Reply(404, "application/json", """{"error":"$code"$extra}"""),
                )

                val errors = listOf(
                    assertIs<SpiderResult.Error>(stops.search { filter { name eq "Náměstí" } }).error,
                    assertIs<SpiderResult.Error>(realtime.alerts()).error,
                    assertIs<SpiderResult.Error>(realtime.vehicleForTrip("T1", "2026-09-28")).error,
                )

                for (error in errors) {
                    assertEquals(code, error.code.wireName)
                    assertEquals(wording, error.message)
                }
            }
        }
    }

    @Test
    fun `a plan limit code in the body code field decides on stop search and realtime too`() = runBlocking<Unit> {
        val codeOnly = Reply(403, "application/json", """{"code":"agreement_inactive","message":"agreement is not active"}""")
        gateway.replies = mapOf("/stops/v1/search" to codeOnly, "/realtime/v1/alerts" to codeOnly)

        val errors = listOf(
            assertIs<SpiderResult.Error>(stops.search { filter { name eq "Náměstí" } }).error,
            assertIs<SpiderResult.Error>(realtime.alerts()).error,
        )

        for (error in errors) {
            assertIs<SpiderError.AgreementInactive>(error)
            assertEquals(403, error.httpStatus)
            assertEquals("agreement_inactive", error.serverCode)
        }
    }

    @Test
    fun `a plain 403 on stop search and realtime stays Unauthorized`() = runBlocking<Unit> {
        val plain403 = Reply(403, "application/json", """{"message":"Access to this API has been disallowed"}""")
        gateway.replies = mapOf("/stops/v1/search" to plain403, "/realtime/v1/alerts" to plain403)

        val errors = listOf(
            assertIs<SpiderResult.Error>(stops.search { filter { name eq "Náměstí" } }).error,
            assertIs<SpiderResult.Error>(realtime.alerts()).error,
        )

        for (error in errors) {
            assertIs<SpiderError.Unauthorized>(error)
            assertEquals(403, error.httpStatus)
            assertEquals(null, error.serverCode)
        }
    }

    @Test
    fun `a stop search limit outside 1 to 50 is a BadRequest without a request`() = runBlocking<Unit> {
        assertOutOfRange("limit", stops.search { filter { name eq "x" }; limit = 0 })
        assertOutOfRange("limit", stops.search { filter { name eq "x" }; limit = 51 })
        assertOutOfRange("limit", stops.near(49.19, 16.61, limit = 51))
        assertOutOfRange("limit", stops.within(49.18, 16.59, 49.21, 16.63, limit = 0))
        assertEquals(emptyList(), gateway.seen.toList())
    }

    @Test
    fun `no vehicle trip ids is an empty result without a request`() = runBlocking<Unit> {
        val vehicles = assertIs<SpiderResult.Success<VehiclePositions>>(realtime.vehicles("2026-09-28", emptyList())).data

        assertEquals(emptyList(), vehicles.vehicles)
        assertEquals(emptyList(), gateway.seen.toList())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `delays with no ids or a blank id is a BadRequest without a request`() = runBlocking<Unit> {
        assertBadRequest("tripIds is required", realtime.delays("2026-09-28", emptyList()))
        assertBadRequest("tripIds is invalid", realtime.delays("2026-09-28", listOf("1:T1", " ")))
        assertBadRequest("tripIds is invalid", realtime.delays("2026-09-28", listOf("")))
        assertEquals(emptyList(), gateway.seen.toList())
    }

    @Suppress("DEPRECATION")
    @Test
    fun `more than 50 realtime trip ids is a BadRequest without a request`() = runBlocking<Unit> {
        val ids = (1..51).map { "1:T$it" }
        assertOutOfRange("tripIds", realtime.vehicles("2026-09-28", ids))
        assertOutOfRange("tripIds", realtime.delays("2026-09-28", ids))
        assertEquals(emptyList(), gateway.seen.toList())

        gateway.replies = mapOf("/realtime/v1/delays" to json("""{"serviceDate":"2026-09-28","delays":[],"missing":[]}"""))
        assertIs<SpiderResult.Success<TripDelays>>(realtime.delays("2026-09-28", ids.take(50) + ids.take(50)))
    }

    @Suppress("DEPRECATION")
    @Test
    fun `delays is one GET with distinct sorted prefixed ids and maps the flat response`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/delays" to json(
                """
                {"serviceDate":"2026-09-28",
                 "delays":[{"tripId":"1:T2","routeId":"1:R1","delaySeconds":90,"scheduleRelationship":"SCHEDULED",
                   "stopTimeUpdates":[{"stopId":"1:S1","departureDelay":90}]}],
                 "missing":["1:T10"],
                 "feedTimestamp":1721385600,"staleSeconds":4}
                """.trimIndent(),
            ),
        )

        val delays = assertIs<SpiderResult.Success<TripDelays>>(
            realtime.delays("2026-09-28", listOf("1:T2", "1:T10", "1:T2", "1:T1")),
        ).data

        val request = gateway.seen.single()
        assertEquals("GET", request.method)
        assertEquals("serviceDate=2026-09-28&tripIds=1%3AT1%2C1%3AT10%2C1%3AT2", request.query)
        assertEquals("2026-09-28", delays.serviceDate)
        assertEquals(listOf("1:T10"), delays.missing)
        val delay = assertIs<TripDelay>(delays.delayFor("1:T2"))
        assertEquals(90, delay.delaySeconds)
        assertEquals("1:S1", delay.stopTimeUpdates.single().stopId)
        assertEquals(null, delays.delayFor("1:T10"))
        assertEquals(4, delays.freshness.staleSeconds)
    }

    @Test
    fun `stop-time updates map their level delays by reliability, partial, missing or absent`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/delays" to json(
                """
                {"serviceDate":"2026-09-28",
                 "delays":[{"tripId":"1:T1","stopTimeUpdates":[
                   {"stopId":"1:S1","arrivalDelay":60,"departureDelay":60,"levelDelays":[
                     {"reliability":"STANDARD","arrivalDelay":60,"departureDelay":60},
                     {"reliability":"SAFE","arrivalDelay":120,"departureDelay":30},
                     {"reliability":"VERY_SAFE","arrivalDelay":180,"departureDelay":0}]},
                   {"stopId":"1:S2","levelDelays":[
                     {"reliability":"STANDARD","arrivalDelay":60},
                     {"reliability":"VERY_SAFE","departureDelay":-30},
                     {"reliability":"EXTREMELY_SAFE","arrivalDelay":999}]},
                   {"stopId":"1:S3","levelDelays":[]},
                   {"stopId":"1:S4"}]}],
                 "missing":[]}
                """.trimIndent(),
            ),
        )

        val updates = assertIs<SpiderResult.Success<TripDelays>>(realtime.delays("2026-09-28", listOf("1:T1")))
            .data.delays.single().stopTimeUpdates

        assertEquals(
            StopLevelDelays(StopLevelDelay(60, 60), StopLevelDelay(120, 30), StopLevelDelay(180, 0)),
            updates[0].levelDelays,
        )
        assertEquals(
            StopLevelDelays(StopLevelDelay(60, null), StopLevelDelay(null, null), StopLevelDelay(null, -30)),
            updates[1].levelDelays,
        )
        assertEquals(null, updates[2].levelDelays)
        assertEquals(null, updates[3].levelDelays)
    }

    @Test
    fun `vehicles and vehicleForTrip send the run's service date and map the vehicle's`() = runBlocking<Unit> {
        val vehicle = """{"tripId":"1:T1","serviceDate":"2026-09-27","latitude":49.2,"longitude":16.6}"""
        gateway.replies = mapOf(
            "/realtime/v1/vehicles" to json("""{"vehicles":[$vehicle],"missing":["1:T2"]}"""),
            "/realtime/v1/vehicles/by-trip/1:T1" to json("""{"vehicle":$vehicle}"""),
        )

        val positions = assertIs<SpiderResult.Success<VehiclePositions>>(
            realtime.vehicles("2026-09-27", listOf("1:T1", "1:T2")),
        ).data
        val update = assertIs<SpiderResult.Success<LiveVehicleUpdate>>(realtime.vehicleForTrip("1:T1", "2026-09-27")).data

        assertEquals(
            listOf("serviceDate=2026-09-27&tripIds=1%3AT1%2C1%3AT2", "serviceDate=2026-09-27"),
            gateway.seen.map { it.query },
        )
        assertEquals("2026-09-27", positions.vehicles.single().serviceDate)
        assertEquals("2026-09-27", update.vehicle?.serviceDate)
    }

    @Test
    fun `vehicleForTrip sends the run's start time and maps the vehicle features`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/vehicles/by-trip/1:T1" to json(
                """
                {"vehicle":{"tripId":"1:T1","serviceDate":"2026-09-27","startTime":"25:10:00","latitude":49.2,
                 "longitude":16.6,"wheelchairAccessible":"WHEELCHAIR_ACCESSIBLE","airConditioning":true,"wifi":false}}
                """.trimIndent(),
            ),
        )

        val vehicle = assertIs<SpiderResult.Success<LiveVehicleUpdate>>(
            realtime.vehicleForTrip("1:T1", "2026-09-27", startTime = "25:10:00"),
        ).data.vehicle
        assertIs<SpiderResult.Success<LiveVehicleUpdate>>(realtime.vehicleForTrip("1:T1", "2026-09-27", startTime = ""))
        assertIs<SpiderResult.Success<LiveVehicleUpdate>>(
            realtime.pollVehicleForTrip("1:T1", "2026-09-27", startTime = "").first(),
        )

        assertEquals(
            listOf("serviceDate=2026-09-27&startTime=25%3A10%3A00", "serviceDate=2026-09-27", "serviceDate=2026-09-27"),
            gateway.seen.map { it.query },
        )
        assertEquals("25:10:00", vehicle?.startTime)
        assertEquals(WheelchairBoarding.POSSIBLE, vehicle?.wheelchairAccessible)
        assertEquals(true, vehicle?.airConditioning)
        assertEquals(false, vehicle?.wifi)
        assertEquals(null, vehicle?.cardPayment)
    }

    @Test
    fun `a malformed vehicle start time is a BadRequest without a request`() = runBlocking<Unit> {
        for (startTime in listOf(" ", "8:10", "08:61:00", "100:00:00", "8h10")) {
            val error = assertIs<SpiderError.BadRequest>(
                assertIs<SpiderResult.Error>(realtime.vehicleForTrip("1:T1", "2026-09-27", startTime)).error,
            )
            assertEquals("startTime", error.field)
            assertEquals("startTime is invalid", error.message)
        }
        assertEquals(emptyList(), gateway.seen.toList())
    }

    @Test
    fun `tripUpdates is one GET with distinct sorted ids and maps runs and modifications`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/trip-updates" to json(
                """
                {"serviceDate":"2026-09-28",
                 "tripUpdates":[
                   {"tripId":"1:T2","startTime":"08:00:00","routeId":"1:R1","delaySeconds":60,
                    "scheduleRelationship":"SCHEDULED","stopTimeUpdates":[{"stopId":"1:S1","arrivalDelay":60}]},
                   {"tripId":"1:T2","startTime":"08:10:00","stopTimeUpdates":[],
                    "modifications":[{"id":"1:M1","startTimes":["08:10:00"],"startStop":{"stopSequence":3},
                      "endStop":{"stopId":"1:S5"},
                      "replacementStops":[{"stopId":"1:RS1","travelTimeToStop":120,"name":"Detour","latitude":49.2,"longitude":16.6}],
                      "propagatedModificationDelay":90,"alertId":"1:A1","lastModifiedTime":1721385600,
                      "shape":"_p~iF~ps|U_ulLnnqC_mqNvxq`@"}]}],
                 "missing":["1:T10"],
                 "feedTimestamp":1721385600,"staleSeconds":4}
                """.trimIndent(),
            ),
        )

        val updates = assertIs<SpiderResult.Success<TripUpdates>>(
            realtime.tripUpdates("2026-09-28", listOf("1:T2", "1:T10", "1:T2")),
        ).data

        val request = gateway.seen.single()
        assertEquals("GET", request.method)
        assertEquals("serviceDate=2026-09-28&tripIds=1%3AT10%2C1%3AT2", request.query)
        assertEquals(listOf("1:T10"), updates.missing)
        assertEquals(4, updates.freshness.staleSeconds)
        assertEquals(listOf("08:00:00", "08:10:00"), updates.updatesFor("1:T2").map { it.startTime })
        val first = assertIs<TripUpdate>(updates.updateFor("1:T2"))
        assertEquals(60, first.delaySeconds)
        assertEquals(emptyList(), first.modifications)
        val modification = updates.updatesFor("1:T2")[1].modifications.single()
        assertEquals(listOf("08:10:00"), modification.startTimes)
        assertEquals(StopSelector(stopSequence = 3, stopId = null), modification.startStop)
        assertEquals(StopSelector(stopSequence = null, stopId = "1:S5"), modification.endStop)
        assertEquals(ReplacementStop("1:RS1", 120, "Detour", 49.2, 16.6), modification.replacementStops.single())
        assertEquals(90, modification.propagatedModificationDelay)
        assertEquals("1:A1", modification.alertId)
        assertEquals(1721385600L, modification.lastModifiedTime?.epochSeconds)
        assertEquals(listOf(LatLon(38.5, -120.2), LatLon(40.7, -120.95), LatLon(43.252, -126.453)), modification.shape)
        assertEquals(null, updates.updateFor("1:T10"))
    }

    @Test
    fun `tripUpdates maps the vehicle a run names, partial or absent`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/trip-updates" to json(
                """
                {"serviceDate":"2026-09-28",
                 "tripUpdates":[
                   {"tripId":"1:T1","stopTimeUpdates":[],
                    "vehicle":{"id":"1:7103","label":"7103","wheelchairAccessible":"WHEELCHAIR_ACCESSIBLE",
                      "airConditioning":true,"wifi":false,"cardPayment":true,"futureField":1}},
                   {"tripId":"1:T2","stopTimeUpdates":[],
                    "vehicle":{"label":"2210","wheelchairAccessible":"UNKNOWN"}},
                   {"tripId":"1:T3","stopTimeUpdates":[],"vehicle":{"wheelchairAccessible":"WHEELCHAIR_INACCESSIBLE"}},
                   {"tripId":"1:T4","stopTimeUpdates":[]}],
                 "missing":[]}
                """.trimIndent(),
            ),
        )

        val updates = assertIs<SpiderResult.Success<TripUpdates>>(
            realtime.tripUpdates("2026-09-28", listOf("1:T1", "1:T2", "1:T3", "1:T4")),
        ).data

        assertEquals(
            TripVehicle("1:7103", "7103", WheelchairBoarding.POSSIBLE, airConditioning = true, wifi = false, cardPayment = true),
            updates.updateFor("1:T1")?.vehicle,
        )
        assertEquals(TripVehicle(null, "2210", null, null, null, null), updates.updateFor("1:T2")?.vehicle)
        assertEquals(WheelchairBoarding.NOT_POSSIBLE, updates.updateFor("1:T3")?.vehicle?.wheelchairAccessible)
        assertEquals(null, updates.updateFor("1:T4")?.vehicle)
    }

    @Test
    fun `tripUpdates maps measured and estimated progress, a never-measured run, a fraction left out, and none`() = runBlocking<Unit> {
        gateway.replies = mapOf(
            "/realtime/v1/trip-updates" to json(
                """
                {"serviceDate":"2026-09-28",
                 "tripUpdates":[
                   {"tripId":"1:T1","stopTimeUpdates":[],
                    "progress":{"type":"measured","stopSequence":5,"departed":true,"fraction":0.4,"timestamp":1790056790,
                     "lastMeasured":{"stopSequence":5,"timestamp":1790056790},"futureField":1}},
                   {"tripId":"1:T2","stopTimeUpdates":[],
                    "progress":{"type":"estimated","stopSequence":7,"departed":true,"fraction":0.25,"timestamp":1790056850,
                     "lastMeasured":{"stopSequence":6,"timestamp":1790056700}}},
                   {"tripId":"1:T3","stopTimeUpdates":[],
                    "progress":{"type":"estimated","stopSequence":1,"departed":false,"timestamp":1790056800,"lastMeasured":null}},
                   {"tripId":"1:T4","stopTimeUpdates":[]}],
                 "missing":[]}
                """.trimIndent(),
            ),
        )

        val updates = assertIs<SpiderResult.Success<TripUpdates>>(
            realtime.tripUpdates("2026-09-28", listOf("1:T1", "1:T2", "1:T3", "1:T4")),
        ).data

        assertEquals(
            TripProgress(
                5, departed = true, fraction = 0.4, timestamp = Instant.fromEpochSeconds(1790056790),
                type = TripProgressType.MEASURED,
                lastMeasured = TripMeasurement(5, Instant.fromEpochSeconds(1790056790)),
            ),
            updates.updateFor("1:T1")?.progress,
        )
        assertEquals(
            TripProgress(
                7, departed = true, fraction = 0.25, timestamp = Instant.fromEpochSeconds(1790056850),
                type = TripProgressType.ESTIMATED,
                lastMeasured = TripMeasurement(6, Instant.fromEpochSeconds(1790056700)),
            ),
            updates.updateFor("1:T2")?.progress,
        )
        assertEquals(
            TripProgress(
                1, departed = false, fraction = null, timestamp = Instant.fromEpochSeconds(1790056800),
                type = TripProgressType.ESTIMATED, lastMeasured = null,
            ),
            updates.updateFor("1:T3")?.progress,
        )
        assertEquals(null, updates.updateFor("1:T4")?.progress)
    }

    @Test
    fun `tripUpdates with no ids, a blank id or more than 50 is a BadRequest without a request`() = runBlocking<Unit> {
        assertBadRequest("tripIds is required", realtime.tripUpdates("2026-09-28", emptyList()))
        assertBadRequest("tripIds is invalid", realtime.tripUpdates("2026-09-28", listOf("1:T1", " ")))
        assertOutOfRange("tripIds", realtime.tripUpdates("2026-09-28", (1..51).map { "1:T$it" }))
        assertEquals(emptyList(), gateway.seen.toList())
    }

    @Test
    fun `a malformed vehicle service date is a BadRequest without a request`() = runBlocking<Unit> {
        val errors = listOf(
            assertIs<SpiderResult.Error>(realtime.vehicles("20260927", listOf("1:T1"))).error,
            assertIs<SpiderResult.Error>(realtime.vehicles("20260927", emptyList())).error,
            assertIs<SpiderResult.Error>(realtime.vehicleForTrip("1:T1", "2026-02-30")).error,
        )

        for (error in errors) {
            val badRequest = assertIs<SpiderError.BadRequest>(error)
            assertEquals("serviceDate", badRequest.field)
            assertEquals("serviceDate is invalid", badRequest.message)
        }
        assertEquals(emptyList(), gateway.seen.toList())
    }
}
