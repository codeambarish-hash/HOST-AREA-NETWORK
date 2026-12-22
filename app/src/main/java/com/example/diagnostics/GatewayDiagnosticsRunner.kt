package com.example.diagnostics

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import com.example.data.local.NetworkTransport
import com.example.data.telemetry.NetworkSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Local gateway reachability diagnostics honoring Wi-Fi vs cellular differences.
 * Never fabricates gateway addresses or assumes reachability when unsupported.
 */
class GatewayDiagnosticsRunner {

    suspend fun runGatewayCheck(
        connectivityManager: ConnectivityManager,
        activeNetwork: Network?,
        snapshot: NetworkSnapshot,
        timeoutMs: Int = 1500
    ): GatewayDiagnosticResult = withContext(Dispatchers.IO) {
        val linkProps: LinkProperties? = runCatching {
            activeNetwork?.let { connectivityManager.getLinkProperties(it) }
        }.getOrNull()

        val interfaceName = linkProps?.interfaceName ?: snapshot.interfaceName
        val localIpv4 = linkProps?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: snapshot.localIpv4
        val localIpv6 = linkProps?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet6Address && !it.isLoopbackAddress }
            ?.hostAddress ?: snapshot.localIpv6

        val routeGateway = linkProps?.routes
            ?.firstOrNull { route ->
                val gw = route.gateway
                route.isDefaultRoute && gw != null && !gw.isAnyLocalAddress
            }
            ?.gateway
            ?.hostAddress
            ?: snapshot.gatewayAddress

        if (routeGateway.isNullOrBlank()) {
            val isMobile = snapshot.transport == NetworkTransport.CELLULAR
            return@withContext GatewayDiagnosticResult(
                interfaceName = interfaceName,
                localIpv4 = localIpv4,
                localIpv6 = localIpv6,
                gatewayAddress = null,
                isReachable = null,
                responseTimeMs = null,
                probeMethod = ProbeMethod.NONE,
                statusLabel = "Gateway information unavailable",
                explanation = if (isMobile) {
                    "Mobile carrier networks typically do not expose a directly reachable local default gateway."
                } else {
                    "No default gateway address was exposed by the active network interface."
                }
            )
        }

        val gwInet = runCatching { InetAddress.getByName(routeGateway) }.getOrNull()
            ?: return@withContext GatewayDiagnosticResult(
                interfaceName = interfaceName,
                localIpv4 = localIpv4,
                localIpv6 = localIpv6,
                gatewayAddress = routeGateway,
                isReachable = null,
                responseTimeMs = null,
                probeMethod = ProbeMethod.NONE,
                statusLabel = "Gateway information unavailable",
                explanation = "Gateway address could not be parsed for probing."
            )

        // Probe router via TCP 80 / 443 / 53 (common router admin/DNS ports) bound to active network
        for ((port, method) in listOf(80 to ProbeMethod.TCP_80, 443 to ProbeMethod.TCP_443, 53 to ProbeMethod.TCP_53)) {
            val ms = runCatching {
                Socket().use { socket ->
                    activeNetwork?.bindSocket(socket)
                    val startNs = System.nanoTime()
                    socket.connect(InetSocketAddress(gwInet, port), timeoutMs)
                    (System.nanoTime() - startNs) / 1_000_000.0
                }
            }.getOrNull()
            if (ms != null) {
                return@withContext GatewayDiagnosticResult(
                    interfaceName = interfaceName,
                    localIpv4 = localIpv4,
                    localIpv6 = localIpv6,
                    gatewayAddress = routeGateway,
                    isReachable = true,
                    responseTimeMs = ms,
                    probeMethod = method,
                    statusLabel = "Reachable",
                    explanation = "Local gateway responded via ${method.label}."
                )
            }
        }

        // Fallback: Java isReachable (ICMP if allowed)
        val icmpMs = runCatching {
            val startNs = System.nanoTime()
            val ok = gwInet.isReachable(timeoutMs)
            if (ok) (System.nanoTime() - startNs) / 1_000_000.0 else null
        }.getOrNull()

        if (icmpMs != null) {
            GatewayDiagnosticResult(
                interfaceName = interfaceName,
                localIpv4 = localIpv4,
                localIpv6 = localIpv6,
                gatewayAddress = routeGateway,
                isReachable = true,
                responseTimeMs = icmpMs,
                probeMethod = ProbeMethod.ICMP,
                statusLabel = "Reachable",
                explanation = "Local gateway responded to ICMP reachability probe."
            )
        } else {
            GatewayDiagnosticResult(
                interfaceName = interfaceName,
                localIpv4 = localIpv4,
                localIpv6 = localIpv6,
                gatewayAddress = routeGateway,
                isReachable = false,
                responseTimeMs = null,
                probeMethod = ProbeMethod.ICMP,
                statusLabel = "Unreachable / Filtered",
                explanation = "Gateway did not answer TCP 80/443/53 or ICMP. Many routers and hotspots block direct probes; if internet works normally, this may be expected firewalling."
            )
        }
    }
}
