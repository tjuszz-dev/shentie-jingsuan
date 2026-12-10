package com.seansun.shentiejingsuan.core

import java.io.Reader
import kotlin.math.abs
import kotlin.math.roundToInt

class MetroExitCatalog private constructor(private val exits: List<Exit>) {
    private data class Exit(val station: String, val code: String?, val lat: Double, val lon: Double)
    private val exitsByStation = exits.groupBy(Exit::station)
    val coveredStations: Set<String> get() = exitsByStation.keys

    fun availableExitCodes(station: String): List<String> =
        exitsByStation[station].orEmpty().mapNotNull(Exit::code).distinct()
            .sortedWith(compareBy({ it.takeWhile(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }, { it }))

    fun nearest(
        lat: Double,
        lon: Double,
        maxDistanceMeters: Int,
        station: String? = null,
        exitCode: String? = null
    ): NearestStationMatch? {
        if (exitCode != null && station == null) return null
        val candidates = if (station == null) exits else exitsByStation[station].orEmpty()
        return nearestMatching(lat, lon, maxDistanceMeters.toDouble(), candidates) { exitCode == null || it.code == exitCode }
    }

    fun nearestForEntranceAlert(
        lat: Double,
        lon: Double,
        radiusMeters: Int,
        accuracyMeters: Float,
        maxAccuracyMeters: Float,
        preferredExitCode: (String) -> String? = { null }
    ): NearestStationMatch? {
        if (accuracyMeters !in 0f..maxAccuracyMeters) return null
        val match = nearestMatching(lat, lon, radiusMeters.toDouble(), exits) ?: return null
        val sameStation = exitsByStation[match.station].orEmpty()
        val preferred = preferredExitCode(match.station)
        if (preferred != null && sameStation.any { it.code == preferred }) {
            return nearestMatching(lat, lon, radiusMeters.toDouble(), sameStation) { it.code == preferred }
        }
        val otherStation = nearestMatching(lat, lon, match.distanceMeters + 15.0, exits) { it.station != match.station }
        if (otherStation != null) return null
        return match
    }

    fun nearestForReminder(
        lat: Double,
        lon: Double,
        radiusMeters: Int,
        accuracyMeters: Float,
        preferredExitCode: (String) -> String? = { null }
    ): NearestStationMatch? {
        if (accuracyMeters !in 0f..radiusMeters.toFloat()) return null
        val distanceBudget = radiusMeters - accuracyMeters.toDouble()
        val match = nearestMatching(lat, lon, distanceBudget, exits) ?: return null
        val ambiguousDistance = match.distanceMeters + 2.0 * accuracyMeters
        val nearbyOtherStation = nearestMatching(lat, lon, ambiguousDistance, exits) { it.station != match.station }
        if (nearbyOtherStation != null) return null
        val sameStation = exitsByStation[match.station].orEmpty()
        val preferred = preferredExitCode(match.station)
        if (preferred != null && sameStation.any { it.code == preferred }) {
            return nearestMatching(lat, lon, distanceBudget, sameStation) { it.code == preferred }
        }
        val ambiguousExit = nearestMatching(lat, lon, ambiguousDistance, sameStation) { it.code != match.exitCode }
        return if (ambiguousExit == null) match else match.copy(exitCode = null, exitNumberAmbiguous = true)
    }

    private fun nearestMatching(
        lat: Double,
        lon: Double,
        maxDistanceMeters: Double,
        candidates: List<Exit>,
        predicate: (Exit) -> Boolean = { true }
    ): NearestStationMatch? {
        // A degree of latitude or longitude is longer than 80 km in the Shanghai area.
        val searchDegrees = (maxDistanceMeters + 1.0) / 80_000
        var best: Exit? = null
        var bestDistance = maxDistanceMeters
        for (exit in candidates) {
            if (abs(exit.lat - lat) > searchDegrees || abs(exit.lon - lon) > searchDegrees) continue
            if (!predicate(exit)) continue
            val distance = ShanghaiStationCoords.preciseDistanceMeters(lat, lon, exit.lat, exit.lon)
            if (distance <= bestDistance && (best == null || distance < bestDistance)) {
                best = exit
                bestDistance = distance
            }
        }
        return best?.let { NearestStationMatch(it.station, bestDistance.roundToInt(), isExit = true, exitCode = it.code) }
    }

    companion object {
        const val SOURCE_URL = "https://zouzou.app/zh/data"
        const val LICENSE_URL = "https://www.openstreetmap.org/copyright"

        fun read(reader: Reader, stationNames: Set<String>): MetroExitCatalog = reader.buffered().useLines { lines ->
            val exits = lines.filter { it.isNotBlank() && !it.startsWith('#') }.mapNotNull { line ->
                val (sourceStation, code, latitude, longitude) = line.split('\t', limit = 5)
                val station = if (sourceStation in stationNames) sourceStation else sourceStation.removeSuffix("站")
                if (station !in stationNames) return@mapNotNull null
                val lat = latitude.toDouble()
                val lon = longitude.toDouble()
                require(lat in 30.0..32.0 && lon in 120.0..122.0) { "Invalid Shanghai exit: $line" }
                Exit(station, code.ifEmpty { null }, lat, lon)
            }.toList()
            MetroExitCatalog(exits)
        }
    }
}
