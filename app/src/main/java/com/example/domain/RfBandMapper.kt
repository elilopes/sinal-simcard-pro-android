package com.example.domain

import com.example.model.NetworkGeneration
import kotlin.math.roundToInt

data class BandFrequencyInfo(
    val bandName: String,
    val frequencyMhz: Int,
    val duplexLabel: String
)

object RfBandMapper {

    fun fromLteEarfcn(earfcn: Int?, explicitBands: IntArray? = null): BandFrequencyInfo? {
        if (earfcn != null && earfcn >= 0) {
            return when (earfcn) {
                in 0..599 -> BandFrequencyInfo("B1", calcLteFreq(2110.0, 0, earfcn), "FDD")
                in 600..1199 -> BandFrequencyInfo("B2", calcLteFreq(1930.0, 600, earfcn), "FDD")
                in 1200..1949 -> BandFrequencyInfo("B3", calcLteFreq(1805.0, 1200, earfcn), "FDD")
                in 1950..2399 -> BandFrequencyInfo("B4", calcLteFreq(2110.0, 1950, earfcn), "FDD")
                in 2400..2649 -> BandFrequencyInfo("B5", calcLteFreq(869.0, 2400, earfcn), "FDD")
                in 2750..3449 -> BandFrequencyInfo("B7", calcLteFreq(2620.0, 2750, earfcn), "FDD")
                in 3450..3799 -> BandFrequencyInfo("B8", calcLteFreq(925.0, 3450, earfcn), "FDD")
                in 9210..9659 -> BandFrequencyInfo("B28", calcLteFreq(758.0, 9210, earfcn), "FDD")
                in 37750..38249 -> BandFrequencyInfo("B38", calcLteFreq(2570.0, 37750, earfcn), "TDD")
                in 38650..39649 -> BandFrequencyInfo("B40", calcLteFreq(2300.0, 38650, earfcn), "TDD")
                in 39650..41589 -> BandFrequencyInfo("B41", calcLteFreq(2496.0, 39650, earfcn), "TDD")
                in 65536..67535 -> BandFrequencyInfo("B66", calcLteFreq(2110.0, 66436, earfcn), "FDD")
                else -> fallbackFromBandArray(explicitBands)
            }
        }
        return fallbackFromBandArray(explicitBands)
    }

    fun fromWcdmaUarfcn(uarfcn: Int?): BandFrequencyInfo? {
        if (uarfcn == null || uarfcn < 0) return null
        return when (uarfcn) {
            in 10562..10838 -> BandFrequencyInfo("B1 (3G)", (uarfcn / 5.0).roundToInt(), "WCDMA")
            in 9662..9938 -> BandFrequencyInfo("B2 (3G)", 1900, "WCDMA")
            in 4357..4458 -> BandFrequencyInfo("B5 (3G)", 850, "WCDMA")
            in 2937..3088 -> BandFrequencyInfo("B8 (3G)", 900, "WCDMA")
            else -> BandFrequencyInfo("UMTS", 2100, "WCDMA")
        }
    }

    fun fromNrArfcn(nrarfcn: Int?, explicitBands: IntArray? = null): BandFrequencyInfo? {
        if (nrarfcn != null && nrarfcn >= 0) {
            return when (nrarfcn) {
                in 422000..434000 -> BandFrequencyInfo("n1", 2100, "5G")
                in 361000..376000 -> BandFrequencyInfo("n3", 1800, "5G")
                in 173800..178800 -> BandFrequencyInfo("n5", 850, "5G")
                in 524000..538000 -> BandFrequencyInfo("n7", 2600, "5G")
                in 151600..160600 -> BandFrequencyInfo("n28", 700, "5G")
                in 460000..480000 -> BandFrequencyInfo("n40", 2300, "5G TDD")
                in 499200..537999 -> BandFrequencyInfo("n41", 2500, "5G TDD")
                in 620000..653333 -> BandFrequencyInfo("n78", 3500, "5G C-Band")
                else -> explicitBands?.firstOrNull()?.let { BandFrequencyInfo("n$it", defaultMhzForBand(it), "5G") }
            }
        }
        return explicitBands?.firstOrNull()?.let { BandFrequencyInfo("n$it", defaultMhzForBand(it), "5G") }
    }

    fun resolveBand(
        generation: NetworkGeneration,
        channel: Int?,
        explicitBands: IntArray? = null
    ): BandFrequencyInfo? {
        return when (generation) {
            NetworkGeneration.G4 -> fromLteEarfcn(channel, explicitBands)
            NetworkGeneration.G3 -> fromWcdmaUarfcn(channel)
            NetworkGeneration.G5 -> fromNrArfcn(channel, explicitBands)
            else -> null
        }
    }

    private fun fallbackFromBandArray(bands: IntArray?): BandFrequencyInfo? {
        val first = bands?.firstOrNull() ?: return null
        return BandFrequencyInfo("B$first", defaultMhzForBand(first), "LTE")
    }

    private fun calcLteFreq(baseLow: Double, nOffs: Int, earfcn: Int): Int {
        return (baseLow + 0.1 * (earfcn - nOffs)).roundToInt()
    }

    private fun defaultMhzForBand(band: Int): Int = when (band) {
        1 -> 2100
        2 -> 1900
        3 -> 1800
        4, 66 -> 2100
        5 -> 850
        7 -> 2600
        8 -> 900
        28 -> 700
        38 -> 2600
        40 -> 2300
        41 -> 2500
        78 -> 3500
        else -> 1800
    }
}
