package com.example.domain

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.model.SpeedTestState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

class CellularSpeedTester(private val connectivityManager: ConnectivityManager) {

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    suspend fun runCellularTest(
        cachedCellularNetwork: Network?,
        onProgress: (SpeedTestState) -> Unit
    ): SpeedTestState = withContext(Dispatchers.IO) {
        onProgress(
            SpeedTestState(
                isRunning = true,
                phaseLabel = "Conectando exclusivamente à interface celular...",
                progress = 0.08f
            )
        )

        val cellularNet = findOrRequestCellularNetwork(cachedCellularNetwork)
        if (cellularNet == null) {
            val failed = SpeedTestState(
                isRunning = false,
                phaseLabel = "Interface celular indisponível",
                progress = 0f,
                testedViaCellularOnly = false,
                errorMessage = "Não foi possível isolar a rede de dados móveis. Verifique se os Dados Móveis estão ativos e fora do Modo Avião."
            )
            onProgress(failed)
            return@withContext failed
        }

        // Phase 1: Ping, Jitter & Packet Loss (8 probes over cellular socket)
        onProgress(
            SpeedTestState(
                isRunning = true,
                phaseLabel = "Medindo Ping, Jitter e Perda de Pacotes (8 amostras)...",
                progress = 0.22f,
                testedViaCellularOnly = true
            )
        )

        val probeCount = 8
        val rtts = mutableListOf<Long>()
        var lost = 0
        val endpoints = listOf("1.1.1.1" to 443, "8.8.8.8" to 443)

        for (i in 0 until probeCount) {
            val target = endpoints[i % endpoints.size]
            val start = System.currentTimeMillis()
            val ok = try {
                cellularNet.socketFactory.createSocket().use { sock ->
                    sock.connect(InetSocketAddress(target.first, target.second), 2200)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (ok) {
                rtts.add((System.currentTimeMillis() - start).coerceAtLeast(1L))
            } else {
                lost++
            }
            delay(80L)
        }

        val packetLossPct = (lost * 100.0) / probeCount
        val avgPing = if (rtts.isNotEmpty()) rtts.average().toLong() else null
        val jitterMs = if (rtts.size >= 2) {
            val diffs = (1 until rtts.size).map { idx -> abs(rtts[idx] - rtts[idx - 1]).toDouble() }
            diffs.average()
        } else {
            0.0
        }

        onProgress(
            SpeedTestState(
                isRunning = true,
                phaseLabel = "Testando velocidade de Download pela operadora...",
                progress = 0.48f,
                pingMs = avgPing,
                jitterMs = jitterMs,
                packetLossPercent = packetLossPct,
                testedViaCellularOnly = true
            )
        )

        // Phase 2: Download over cellular Network
        val downloadMbps = measureDownloadMbps(cellularNet)

        onProgress(
            SpeedTestState(
                isRunning = true,
                phaseLabel = "Testando velocidade de Upload pela operadora...",
                progress = 0.78f,
                pingMs = avgPing,
                jitterMs = jitterMs,
                packetLossPercent = packetLossPct,
                downloadMbps = downloadMbps,
                testedViaCellularOnly = true
            )
        )

        // Phase 3: Upload over cellular Network
        val uploadMbps = measureUploadMbps(cellularNet)

        val conclusion = buildCongestionConclusion(
            avgPing = avgPing,
            jitter = jitterMs,
            loss = packetLossPct,
            down = downloadMbps,
            up = uploadMbps
        )

        val finalState = SpeedTestState(
            isRunning = false,
            phaseLabel = "Teste celular concluído",
            progress = 1f,
            pingMs = avgPing,
            jitterMs = jitterMs,
            packetLossPercent = packetLossPct,
            downloadMbps = downloadMbps,
            uploadMbps = uploadMbps,
            testedViaCellularOnly = true,
            conclusion = conclusion,
            errorMessage = if (avgPing == null && downloadMbps == null) {
                "Sem tráfego IP na rede celular da operadora."
            } else null,
            lastTestedFormatted = timeFmt.format(Date())
        )
        onProgress(finalState)
        finalState
    }

    private suspend fun findOrRequestCellularNetwork(cached: Network?): Network? {
        if (cached != null) {
            val caps = connectivityManager.getNetworkCapabilities(cached)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return cached
            }
        }
        @Suppress("DEPRECATION")
        for (net in connectivityManager.allNetworks) {
            val caps = connectivityManager.getNetworkCapabilities(net)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return net
            }
        }

        return withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine { cont ->
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        try {
                            connectivityManager.unregisterNetworkCallback(this)
                        } catch (_: Exception) {
                        }
                        if (cont.isActive) cont.resume(network)
                    }

                    override fun onUnavailable() {
                        try {
                            connectivityManager.unregisterNetworkCallback(this)
                        } catch (_: Exception) {
                        }
                        if (cont.isActive) cont.resume(null)
                    }
                }
                try {
                    connectivityManager.requestNetwork(request, cb)
                    cont.invokeOnCancellation {
                        try {
                            connectivityManager.unregisterNetworkCallback(cb)
                        } catch (_: Exception) {
                        }
                    }
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    private fun measureDownloadMbps(network: Network): Double? {
        val urls = listOf(
            "https://speed.cloudflare.com/__down?bytes=2500000",
            "https://proof.ovh.net/files/1Mb.dat"
        )
        for (rawUrl in urls) {
            try {
                val conn = (network.openConnection(URL(rawUrl)) as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 6000
                    requestMethod = "GET"
                    useCaches = false
                }
                conn.connect()
                if (conn.responseCode in 200..299) {
                    val startNs = System.nanoTime()
                    var totalBytes = 0L
                    val buf = ByteArray(16 * 1024)
                    val input: InputStream = conn.inputStream
                    input.use { stream ->
                        while (true) {
                            val read = stream.read(buf)
                            if (read <= 0) break
                            totalBytes += read
                            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                            if (elapsedMs >= 4_500L) break
                        }
                    }
                    conn.disconnect()
                    val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    if (totalBytes > 0) {
                        return (totalBytes * 8.0) / (elapsedSec * 1_000_000.0)
                    }
                } else {
                    conn.disconnect()
                }
            } catch (_: Exception) {
                // Try fallback URL
            }
        }
        return null
    }

    private fun measureUploadMbps(network: Network): Double? {
        return try {
            val payloadSize = 512 * 1024 // 512 KB upload chunk
            val payload = ByteArray(payloadSize) { 0x41 }
            val conn = (network.openConnection(URL("https://speed.cloudflare.com/__up")) as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 6000
                doOutput = true
                requestMethod = "POST"
                setFixedLengthStreamingMode(payloadSize)
                setRequestProperty("Content-Type", "application/octet-stream")
                useCaches = false
            }
            val startNs = System.nanoTime()
            conn.outputStream.use { out ->
                out.write(payload)
                out.flush()
            }
            val code = conn.responseCode
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            conn.disconnect()
            if (code in 200..299) {
                (payloadSize * 8.0) / (elapsedSec * 1_000_000.0)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildCongestionConclusion(
        avgPing: Long?,
        jitter: Double,
        loss: Double,
        down: Double?,
        up: Double?
    ): String {
        return when {
            avgPing == null || loss >= 50.0 ->
                "Perda severa de pacotes (${"%.0f".format(loss)}%) na rede celular — forte indício de falha ou bloqueio de dados na torre da operadora."
            loss > 0.0 ->
                "Perda de pacotes detectada (${"%.1f".format(loss)}%) com jitter de ${"%.1f".format(jitter)} ms — indica instabilidade/congestionamento na ERB."
            jitter > 45.0 || avgPing > 180L ->
                "Latência (${avgPing} ms) ou jitter (${"%.1f".format(jitter)} ms) elevados — torre da operadora com congestionamento."
            down != null && down < 1.5 ->
                "Conexão sem perda, porém baixa taxa de download (${"%.2f".format(down)} Mbps) — saturação de banda na célula."
            else ->
                "Desempenho celular saudável: 0% perda, ping ${avgPing} ms, download ${down?.let { "%.2f".format(it) } ?: "--"} Mbps, upload ${up?.let { "%.2f".format(it) } ?: "--"} Mbps."
        }
    }
}
