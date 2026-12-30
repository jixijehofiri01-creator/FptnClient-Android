package com.example.vpn.tunnel

import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight zero-dependency IPv4 TCP TLS ClientHello SNI inspector supporting:
 * 1. Single-segment ClientHello on ANY TCP destination port (not limited to port 443).
 * 2. 2-segment fragmented IPv4 TCP ClientHello reassembly (with RFC 1982 uint32 sequence wrap-around
 *    handling, strict 4 KiB buffer cap per flow, bounded flow table, and 5-second stale eviction).
 */
class TlsSniInspector {

    private class PendingFragment(
        val firstSeq: Long,
        val firstBytes: ByteArray,
        val createdAtMs: Long,
    )

    private val pendingByFlow = ConcurrentHashMap<Long, PendingFragment>()

    fun clear() {
        pendingByFlow.clear()
    }

    /**
     * Inspects an outbound IPv4 TCP packet and returns the lowercase TLS SNI hostname if a complete
     * ClientHello (single packet or 2-segment reassembled) is present; otherwise null.
     */
    fun inspectIpv4TcpPacket(packet: ByteArray, length: Int, nowMs: Long = System.currentTimeMillis()): String? {
        if (length < 46) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        if ((packet[9].toInt() and 0xFF) != 6) return null // TCP only

        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return null
        val tcpHeaderLen = ((packet[ihl + 12].toInt() ushr 4) and 0x0F) * 4
        if (tcpHeaderLen < 20) return null
        val payloadOffset = ihl + tcpHeaderLen
        val ipTotalLen = (((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF))
            .coerceIn(payloadOffset, length)
        val payloadLen = ipTotalLen - payloadOffset
        if (payloadLen <= 0) return null

        val flowKey = computeIpv4TcpFlowKey(packet, ihl)
        val seq = readUint32(packet, ihl + 4)

        // Check if this packet is the second segment completing a previously buffered ClientHello
        val existing = pendingByFlow[flowKey]
        if (existing != null) {
            if (nowMs - existing.createdAtMs > FRAGMENT_TTL_MS) {
                pendingByFlow.remove(flowKey, existing)
            } else {
                val expectedSecondSeq = (existing.firstSeq + existing.firstBytes.size.toLong()) and 0xFFFFFFFFL
                if (seq == expectedSecondSeq) {
                    pendingByFlow.remove(flowKey, existing)
                    val combinedLen = (existing.firstBytes.size + payloadLen).coerceAtMost(MAX_REASSEMBLED_BYTES)
                    val combined = ByteArray(combinedLen)
                    System.arraycopy(existing.firstBytes, 0, combined, 0, existing.firstBytes.size)
                    val copyLen = combinedLen - existing.firstBytes.size
                    if (copyLen > 0) {
                        System.arraycopy(packet, payloadOffset, combined, existing.firstBytes.size, copyLen)
                    }
                    return parseSniFromTlsPayload(combined, 0, combined.size)
                }
            }
        }

        // Fast check: TLS Handshake record (0x16) + TLS 1.0..1.3 record version (0x03 0x00..0x04) + ClientHello (0x01)
        if (!looksLikeTlsClientHelloStart(packet, payloadOffset, payloadLen)) {
            return null
        }

        // Try single-packet extraction first (fast zero-copy path for >98% of handshakes)
        parseSniFromTlsPayload(packet, payloadOffset, payloadLen)?.let { return it }

        // If ClientHello appears truncated (record length exceeds current TCP segment payload),
        // buffer segment #1 so segment #2 can complete SNI extraction!
        if (payloadLen in 6..MAX_FIRST_FRAGMENT_BYTES) {
            val tlsRecordLen = ((packet[payloadOffset + 3].toInt() and 0xFF) shl 8) or
                (packet[payloadOffset + 4].toInt() and 0xFF)
            if (tlsRecordLen + 5 > payloadLen && tlsRecordLen <= MAX_REASSEMBLED_BYTES) {
                if (pendingByFlow.size >= MAX_PENDING_FLOWS) {
                    evictStaleFragments(nowMs)
                }
                if (pendingByFlow.size < MAX_PENDING_FLOWS) {
                    pendingByFlow[flowKey] = PendingFragment(
                        firstSeq = seq,
                        firstBytes = packet.copyOfRange(payloadOffset, payloadOffset + payloadLen),
                        createdAtMs = nowMs,
                    )
                }
            }
        }
        return null
    }

    fun hasPendingFragment(packet: ByteArray, length: Int): Boolean {
        if (pendingByFlow.isEmpty() || length < 40) return false
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4 || (packet[9].toInt() and 0xFF) != 6) return false
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return false
        return pendingByFlow.containsKey(computeIpv4TcpFlowKey(packet, ihl))
    }

    private fun evictStaleFragments(nowMs: Long) {
        val cutoff = nowMs - FRAGMENT_TTL_MS
        pendingByFlow.entries.removeIf { it.value.createdAtMs < cutoff }
        if (pendingByFlow.size >= MAX_PENDING_FLOWS) {
            val oldestKeys = pendingByFlow.entries
                .sortedBy { it.value.createdAtMs }
                .take(MAX_PENDING_FLOWS / 2)
                .map { it.key }
            for (k in oldestKeys) pendingByFlow.remove(k)
        }
    }

    companion object {
        private const val FRAGMENT_TTL_MS = 5_000L
        private const val MAX_PENDING_FLOWS = 256
        private const val MAX_FIRST_FRAGMENT_BYTES = 2048
        private const val MAX_REASSEMBLED_BYTES = 4096

        /**
         * Fast 6-byte check whether a TCP payload starts with a TLS ClientHello record on ANY port.
         */
        fun looksLikeTlsClientHelloStart(buf: ByteArray, payloadOffset: Int, payloadLen: Int): Boolean {
            if (payloadLen < 6 || payloadOffset + 6 > buf.size) return false
            val contentType = buf[payloadOffset].toInt() and 0xFF
            val verMajor = buf[payloadOffset + 1].toInt() and 0xFF
            val verMinor = buf[payloadOffset + 2].toInt() and 0xFF
            val handshakeType = buf[payloadOffset + 5].toInt() and 0xFF
            return contentType == 0x16 && verMajor == 0x03 && verMinor in 0x00..0x04 && handshakeType == 0x01
        }

        /**
         * Stateless single-packet IPv4 TCP ClientHello SNI extractor (works on ANY TCP port, not just 443).
         */
        fun extractSinglePacketSniIpv4(packet: ByteArray, length: Int): String? {
            if (length < 52) return null
            val version = (packet[0].toInt() ushr 4) and 0x0F
            if (version != 4) return null
            if ((packet[9].toInt() and 0xFF) != 6) return null
            val ihl = (packet[0].toInt() and 0x0F) * 4
            if (ihl < 20 || length < ihl + 20) return null
            val tcpHeaderLen = ((packet[ihl + 12].toInt() ushr 4) and 0x0F) * 4
            if (tcpHeaderLen < 20) return null
            val payloadOffset = ihl + tcpHeaderLen
            val ipTotalLen = (((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF))
                .coerceIn(payloadOffset, length)
            val payloadLen = ipTotalLen - payloadOffset
            if (!looksLikeTlsClientHelloStart(packet, payloadOffset, payloadLen)) return null
            return parseSniFromTlsPayload(packet, payloadOffset, payloadLen)
        }

        /**
         * Parses the TLS SNI hostname from a TLS record payload starting at [offset].
         */
        fun parseSniFromTlsPayload(buf: ByteArray, offset: Int, len: Int): String? {
            if (len < 44 || offset + len > buf.size) return null
            if (!looksLikeTlsClientHelloStart(buf, offset, len)) return null
            val end = offset + len
            // 5B TLS record header + 4B handshake header + 2B client version + 32B random
            var pos = offset + 5 + 4 + 2 + 32
            if (pos >= end) return null
            val sessionIdLen = buf[pos].toInt() and 0xFF
            pos += 1 + sessionIdLen
            if (pos + 2 > end) return null
            val cipherSuitesLen = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            pos += 2 + cipherSuitesLen
            if (pos + 1 > end) return null
            val compressionLen = buf[pos].toInt() and 0xFF
            pos += 1 + compressionLen
            if (pos + 2 > end) return null
            val extensionsLen = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            pos += 2
            val extensionsEnd = (pos + extensionsLen).coerceAtMost(end)

            while (pos + 4 <= extensionsEnd) {
                val extType = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
                val extLen = ((buf[pos + 2].toInt() and 0xFF) shl 8) or (buf[pos + 3].toInt() and 0xFF)
                pos += 4
                if (pos + extLen > extensionsEnd) break
                if (extType == 0x0000 && extLen >= 5) {
                    val nameType = buf[pos + 2].toInt() and 0xFF
                    val nameLen = ((buf[pos + 3].toInt() and 0xFF) shl 8) or (buf[pos + 4].toInt() and 0xFF)
                    if (nameType == 0 && pos + 5 + nameLen <= extensionsEnd && nameLen in 3..253) {
                        val host = String(buf, pos + 5, nameLen, Charsets.US_ASCII).lowercase()
                        if (isValidSniHostname(host)) return host
                    }
                }
                pos += extLen
            }
            return null
        }

        private fun isValidSniHostname(host: String): Boolean {
            if (host.length < 3 || !host.contains('.')) return false
            for (ch in host) {
                val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '.' || ch == '-' || ch == '_'
                if (!ok) return false
            }
            return true
        }

        private fun computeIpv4TcpFlowKey(packet: ByteArray, ihl: Int): Long {
            val dstIp = ((packet[16].toLong() and 0xFFL) shl 24) or
                ((packet[17].toLong() and 0xFFL) shl 16) or
                ((packet[18].toLong() and 0xFFL) shl 8) or
                (packet[19].toLong() and 0xFFL)
            val srcPort = (((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)).toLong()
            val dstPort = (((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)).toLong()
            return (srcPort shl 48) or (dstPort shl 32) or dstIp
        }

        private fun readUint32(packet: ByteArray, offset: Int): Long =
            ((packet[offset].toLong() and 0xFFL) shl 24) or
                ((packet[offset + 1].toLong() and 0xFFL) shl 16) or
                ((packet[offset + 2].toLong() and 0xFFL) shl 8) or
                (packet[offset + 3].toLong() and 0xFFL)
    }
}
