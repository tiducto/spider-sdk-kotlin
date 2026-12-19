package eu.tiducto.spider.client.architecture

import eu.tiducto.spider.contract.places.PlaceHitDto
import eu.tiducto.spider.contract.places.PlaceSearchResponse
import eu.tiducto.spider.contract.stops.StopHit
import eu.tiducto.spider.contract.stops.StopSearchRequest
import eu.tiducto.spider.contract.stops.StopSearchResponse
import eu.tiducto.spider.contract.realtime.ActivePeriodDto
import eu.tiducto.spider.contract.realtime.AlertDto
import eu.tiducto.spider.contract.realtime.AlertsResponseDto
import eu.tiducto.spider.contract.realtime.DelayDto
import eu.tiducto.spider.contract.realtime.DelaysResponseDto
import eu.tiducto.spider.contract.realtime.InformedEntityDto
import eu.tiducto.spider.contract.realtime.LevelDelayDto
import eu.tiducto.spider.contract.realtime.ReplacementStopDto
import eu.tiducto.spider.contract.realtime.StopSelectorDto
import eu.tiducto.spider.contract.realtime.StopTimeUpdateDto
import eu.tiducto.spider.contract.realtime.TripMeasurementDto
import eu.tiducto.spider.contract.realtime.TripModificationDto
import eu.tiducto.spider.contract.realtime.TripProgressDto
import eu.tiducto.spider.contract.realtime.TripUpdateDto
import eu.tiducto.spider.contract.realtime.TripUpdateVehicleDto
import eu.tiducto.spider.contract.realtime.TripUpdatesResponseDto
import eu.tiducto.spider.contract.realtime.VehicleByTripResponseDto
import eu.tiducto.spider.contract.realtime.VehicleDto
import eu.tiducto.spider.contract.realtime.VehiclesResponseDto
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Cross-repo pin: the hand-written wire types (`eu.tiducto.spider.contract.stops`, `.places` and `.realtime`) must match
 * their published per-surface OpenAPI docs (from `tiducto/spider-contract`, kept in sync by
 * `scripts/generate-contract.sh`). Field-set comparison, never codegen; jvmTest so it reads the specs off
 * the classpath. The routing analog is `RoutingWireContractTest`.
 */
class OpenApiPinTest {

    private fun schemas(resource: String) =
        (this::class.java.getResource(resource)?.readText()
            ?: fail("$resource fixture missing under client/src/jvmTest/resources — refresh via scripts/generate-contract.sh"))
            .let { Json.parseToJsonElement(it).jsonObject }
            .getValue("components").jsonObject.getValue("schemas").jsonObject

    private fun sdkFields(descriptor: SerialDescriptor): Set<String> =
        (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.toSet()

    private fun check(resource: String, pairs: List<Pair<String, SerialDescriptor>>) {
        val schemas = schemas(resource)
        val mismatches = pairs.mapNotNull { (component, descriptor) ->
            val spec = schemas[component]?.jsonObject?.get("properties")?.jsonObject?.keys
                ?: fail("$resource is missing component `$component`")
            val sdk = sdkFields(descriptor)
            if (spec == sdk) null
            else "$component: spec-only=${(spec - sdk).sorted()} sdk-only=${(sdk - spec).sorted()}"
        }
        assertEquals(
            emptyList<String>(),
            mismatches,
            "wire types drifted from $resource — reconcile the SDK types with the contract.",
        )
    }

    @Test
    fun `stops wire types match stops-openapi`() = check(
        "/stops-openapi.json",
        listOf(
            "StopSearchRequest" to StopSearchRequest.serializer().descriptor,
            "StopSearchResponse" to StopSearchResponse.serializer(StopHit.serializer()).descriptor,
            "StopHit" to StopHit.serializer().descriptor,
        ),
    )

    @Test
    fun `places wire types match places-openapi`() = check(
        "/places-openapi.json",
        listOf(
            "PlaceSearchResponse" to PlaceSearchResponse.serializer().descriptor,
            "PlaceHit" to PlaceHitDto.serializer().descriptor,
        ),
    )

    @Test
    fun `realtime wire types match realtime-openapi`() = check(
        "/realtime-openapi.json",
        listOf(
            "VehiclesResponse" to VehiclesResponseDto.serializer().descriptor,
            "VehicleByTripResponse" to VehicleByTripResponseDto.serializer().descriptor,
            "Vehicle" to VehicleDto.serializer().descriptor,
            "TripUpdatesResponse" to TripUpdatesResponseDto.serializer().descriptor,
            "TripUpdate" to TripUpdateDto.serializer().descriptor,
            "TripUpdateVehicle" to TripUpdateVehicleDto.serializer().descriptor,
            "TripProgress" to TripProgressDto.serializer().descriptor,
            "TripMeasurement" to TripMeasurementDto.serializer().descriptor,
            "TripModification" to TripModificationDto.serializer().descriptor,
            "StopSelector" to StopSelectorDto.serializer().descriptor,
            "ReplacementStop" to ReplacementStopDto.serializer().descriptor,
            "DelaysResponse" to DelaysResponseDto.serializer().descriptor,
            "Delay" to DelayDto.serializer().descriptor,
            "StopTimeUpdate" to StopTimeUpdateDto.serializer().descriptor,
            "LevelDelay" to LevelDelayDto.serializer().descriptor,
            "AlertsResponse" to AlertsResponseDto.serializer().descriptor,
            "Alert" to AlertDto.serializer().descriptor,
            "ActivePeriod" to ActivePeriodDto.serializer().descriptor,
            "InformedEntity" to InformedEntityDto.serializer().descriptor,
        ),
    )
}
