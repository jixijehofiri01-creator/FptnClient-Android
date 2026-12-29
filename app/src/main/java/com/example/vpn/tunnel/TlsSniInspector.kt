package com.example.vpn.tunnel

import java.util.concurrent.ConcurrentHashMap

/**
 * Zero-dependency TLS ClientHello SNI parser and bounded TCP reassembler for IPv4 TCP flows.
 *
 * Supports:
 * - Any TCP destination port (443, 8443, 2053, 2083, 2087, 2096, custom TLS ports, etc.)
 * - Multi-segment fragmented TLS ClientHello handshakes (e.g., Chrome ML-KEM/Kyber >1400B
 *   ClientHello split across 2 TCP segments, or DPI split-record first packets of 1..20 bytes)
 * - Near-zero overhead on steady-state encrypted data frames (`0x17` Application Data is rejected
 *   in 2 byte comparisons with zero allocations).
 */
object TlsSniInspector {

    /**
     * Ultra-fast check (~3 instructions, zero allocations) whether an IPv4 TCP packet could be the
     * beginning of a TLS ClientHello record (even if truncated to 1..5 bytes in segment 1).
     */
    fun looksLikeTlsClientHelloStart(packet: ByteArray, length: Int, ihl: Int): Boolean {
        if (ihl < 20 || length < ihl + 21) return false
        if ((packet[9].toInt() and 0xFF) != 6) return false
        val tcpHeaderLen = ((packet[ihl + 12].toInt() and 0xF0) ushr 4) * 4
        if (tcpHeaderLen < 20) return false
        val payloadOffset = ihl + tcpHeaderLen
        val payloadLen = length - payloadOffset
        if (payloadLen <= 0) return false

        // Byte 0: TLS ContentType == Handshake (0x16)
        if ((packet[payloadOffset].toInt() and 0xFF) != 0x16) return false
        // Byte 1: TLS record major version == 0x03 (SSL 3.0 / TLS 1.0..1.3)
        if (payloadLen >= 2 && (packet[payloadOffset + 1].toInt() and 0xFF) != 0x03) return false
        // Byte 2: TLS record minor version in 0x00..0x04
        if (payloadLen >= 3) {
            val minor = packet[payloadOffset + 2].toInt() and 0xFF
            if (minor > 0x04) return false
        }
        // Byte 5: HandshakeType == ClientHello (0x01)
        if (payloadLen >= 6 && (packet[payloadOffset + 5].toInt() and 0xFF) != 0x01) return false
        return true
    }

    /**
     * Parses SNI hostname from a raw TLS Handshake ClientHello record buffer (starting at byte 0 = 0x16).
     * Returns `null` if the record is not a ClientHello, is truncated before the SNI extension,
     * or does not include a valid `server_name` extension.
     */
    fun extractSniFromTlsRecord(data: ByteArray, offset: Int, length: Int): String? {
        val end = offset + length
        if (offset < 0 || length < 44 || end > data.size) return null
        if ((data[offset].toInt() and 0xFF) != 0x16) return null
        if ((data[offset + 1].toInt() and 0xFF) != 0x03) return null
        val minor = data[offset + 2].toInt() and 0xFF
        if (minor > 0x04) return null
        if ((data[offset + 5].toInt() and 0xFF) != 0x01) return null

        // Record header (5) + Handshake header (4) + ClientVersion (2) + Random (32) = 43
        var pos = offset + 43
        if (pos >= end) return null
        val sessionIdLen = data[pos].toInt() and 0xFF
        pos += 1 + sessionIdLen
        if (pos + 2 > end) return null
        val cipherSuitesLen = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
        pos += 2 + cipherSuitesLen
        if (pos + 1 > end) return null
        val compressionLen = data[pos].toInt() and 0xFF
        pos += 1 + compressionLen
        if (pos + 2 > end) return null
        val extensionsLen = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
        pos += 2
        val extensionsEnd = (pos + extensionsLen).coerceAtMost(end)

        while (pos + 4 <= extensionsEnd) {
            val extType = ((data[pos].toInt() and 0xFF) shl 8) or (data[pos + 1].toInt() and 0xFF)
            val extLen = ((data[pos + 2].toInt() and 0xFF) shl 8) or (data[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + extLen > extensionsEnd) break
            if (extType == 0x0000 && extLen >= 5) {
                val nameType = data[pos + 2].toInt() and 0xFF
                val nameLen = ((data[pos + 3].toInt() and 0xFF) shl 8) or (data[pos + 4].toInt() and 0xFF)
                if (nameType == 0 && pos + 5 + nameLen <= extensionsEnd && nameLen in 3..253) {
                    return String(data, pos + 5, nameLen, Charsets.US_ASCII).lowercase()
                }
            }
            pos += extLen
        }
        return null
    }

    /**
     * Single-packet IPv4 TCP ClientHello SNI extractor (works on any TCP destination port).
     */
    fun extractSniFromIpv4TcpPacket(packet: ByteArray, length: Int): String? {
        if (length < 41) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return null
        if ((packet[9].toInt() and 0xFF) != 6) return null
        val tcpHeaderLen = ((packet[ihl + 12].toInt() and 0xF0) ushr 4) * 4
        if (tcpHeaderLen < 20) return null
        val payloadOffset = ihl + tcpHeaderLen
        val payloadLen = length - payloadOffset
        if (payloadLen < 44) return null
        return extractSniFromTlsRecord(packet, payloadOffset, payloadLen)
    }

    internal fun computeIpv4TcpFlowKey(packet: ByteArray, ihl: Int): Long {
        val srcIp = ((packet[12].toInt() and 0xFF) shl 24) or
            ((packet[13].toInt() and 0xFF) shl 16) or
            ((packet[14].toInt() and 0xFF) shl 8) or
            (packet[15].toInt() and 0xFF)
        val dstIp = ((packet[16].toInt() and 0xFF) shl 24) or
            ((packet[17].toInt() and 0xFF) shl 16) or
            ((packet[18].toInt() and 0xFF) shl 8) or
            (packet[19].toInt() and 0xFF)
        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        val ports = (srcPort.toLong() shl 16) or (dstPort.toLong() and 0xFFFFL)
        val ips = (srcIp.toLong() shl 32) or (dstIp.toLong() and 0xFFFFFFFFL)
        var x = ips xor (ports * -7046029254386353131L)
        x = (x xor (x ushr 30)) * -4658895280553007687L
        x = (x xor (x ushr 27)) * -7723592293110705685L
        return x xor (x ushr 31)
    }
}

/**
 * Bounded per-flow TCP reassembler for fragmented TLS ClientHello handshakes (e.g., 2+ TCP segments).
 * Fast-path safe: checks a single volatile flag when no fragmented ClientHello is active.
 */
class TlsClientHelloReassembler(
    private val maxFlows: Int = 64,
    private val maxBufferBytes: Int = 2560,
    private val entryTtlMs: Long = 4_000L,
) {
    private class PendingClientHello(
        val buf: ByteArray,
        var size: Int,
        var expectedNextSeq: Long,
        var segments: Int,
        val createdAtMs: Long,
        var expectedRecordBytes: Int,
    )

    private val pending = ConcurrentHashMap<Long, PendingClientHello>()

    @Volatile
    private var hasEntries: Boolean = false

    fun hasPendingFlow(packet: ByteArray, length: Int, ihl: Int): Boolean {
        if (!hasEntries) return false
        if (ihl < 20 || length < ihl + 20 || (packet[9].toInt() and 0xFF) != 6) return false
        val key = TlsSniInspector.computeIpv4TcpFlowKey(packet, ihl)
        return pending.containsKey(key)
    }

    fun inspectIpv4TcpPacket(
        packet: ByteArray,
        length: Int,
        nowMs: Long = System.currentTimeMillis(),
    ): String? {
        if (length < 40) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 20) return null
        if ((packet[9].toInt() and 0xFF) != 6) return null

        val tcpHeaderLen = ((packet[ihl + 12].toInt() and 0xF0) ushr 4) * 4
        if (tcpHeaderLen < 20 || length < ihl + tcpHeaderLen) return null
        val tcpFlags = packet[ihl + 13].toInt() and 0xFF
        val payloadOffset = ihl + tcpHeaderLen
        val payloadLen = length - payloadOffset

        // On FIN/RST, discard any pending buffer for this flow
        if ((tcpFlags and 0x05) != 0) {
            if (hasEntries) {
                val key = TlsSniInspector.computeIpv4TcpFlowKey(packet, ihl)
                if (pending.remove(key) != null) {
                    hasEntries = pending.isNotEmpty()
                }
            }
            return null
        }

        if (payloadLen <= 0) return null

        val flowKey = if (hasEntries) TlsSniInspector.computeIpv4TcpFlowKey(packet, ihl) else 0L
        val existing = if (hasEntries) pending[flowKey] else null

        if (existing != null) {
            if (nowMs - existing.createdAtMs > entryTtlMs) {
                pending.remove(flowKey)
                hasEntries = pending.isNotEmpty()
                return inspectFreshSegment(packet, length, ihl, payloadOffset, payloadLen, nowMs)
            }
            val tcpSeq = readUint32(packet, ihl + 4)
            // Ignore exact duplicate retransmission of already-buffered bytes
            val prevStartSeq = (existing.expectedNextSeq - existing.size.toLong()) and 0xFFFFFFFFL
            if (tcpSeq == prevStartSeq) return null

            if (tcpSeq == existing.expectedNextSeq) {
                val toCopy = payloadLen.coerceAtMost(existing.buf.size - existing.size)
                if (toCopy > 0) {
                    System.arraycopy(packet, payloadOffset, existing.buf, existing.size, toCopy)
                    existing.size += toCopy
                    existing.expectedNextSeq = (existing.expectedNextSeq + payloadLen.toLong()) and 0xFFFFFFFFL
                    existing.segments += 1
                    if (existing.expectedRecordBytes == 0 && existing.size >= 5) {
                        val recLen = ((existing.buf[3].toInt() and 0xFF) shl 8) or (existing.buf[4].toInt() and 0xFF)
                        existing.expectedRecordBytes = (5 + recLen).coerceAtMost(maxBufferBytes)
                    }
                }
                val sni = TlsSniInspector.extractSniFromTlsRecord(existing.buf, 0, existing.size)
                if (sni != null) {
                    pending.remove(flowKey)
                    hasEntries = pending.isNotEmpty()
                    return sni
                }
                val recordHeaderInvalid = existing.size >= 6 &&
                    ((existing.buf[1].toInt() and 0xFF) != 0x03 ||
                        (existing.buf[2].toInt() and 0xFF) > 0x04 ||
                        (existing.buf[5].toInt() and 0xFF) != 0x01)
                val completeWithoutSni = existing.expectedRecordBytes > 0 && existing.size >= existing.expectedRecordBytes
                if (recordHeaderInvalid || completeWithoutSni || existing.size >= maxBufferBytes || existing.segments >= 4) {
                    pending.remove(flowKey)
                    hasEntries = pending.isNotEmpty()
                }
                return null
            } else {
                // Out-of-order segment we can't safely stitch sequentially: drop pending entry cleanly
                pending.remove(flowKey)
                hasEntries = pending.isNotEmpty()
                return null
            }
        }

        return inspectFreshSegment(packet, length, ihl, payloadOffset, payloadLen, nowMs)
    }

    private fun inspectFreshSegment(
        packet: ByteArray,
        length: Int,
        ihl: Int,
        payloadOffset: Int,
        payloadLen: Int,
        nowMs: Long,
    ): String? {
        if (!TlsSniInspector.looksLikeTlsClientHelloStart(packet, length, ihl)) return null

        // Fast zero-allocation path for unfragmented ClientHello packets
        val directSni = TlsSniInspector.extractSniFromTlsRecord(packet, payloadOffset, payloadLen)
        if (directSni != null) return directSni

        // Determine if this ClientHello is genuinely truncated across TCP segments
        val expectedRecordBytes = if (payloadLen >= 5) {
            val recLen = ((packet[payloadOffset + 3].toInt() and 0xFF) shl 8) or
                (packet[payloadOffset + 4].toInt() and 0xFF)
            if (recLen !in 1..16384) return null
            5 + recLen
        } else {
            0
        }
        val isTruncated = payloadLen < 6 || (expectedRecordBytes > 0 && payloadLen < expectedRecordBytes)
        if (!isTruncated || payloadLen >= maxBufferBytes) return null

        evictIfNeeded(nowMs)
        val allocSize = if (expectedRecordBytes > 0) {
            expectedRecordBytes.coerceIn(payloadLen.coerceAtLeast(128), maxBufferBytes)
        } else {
            maxBufferBytes
        }
        val buf = ByteArray(allocSize)
        val copyLen = payloadLen.coerceAtMost(buf.size)
        System.arraycopy(packet, payloadOffset, buf, 0, copyLen)
        val tcpSeq = readUint32(packet, ihl + 4)
        val key = TlsSniInspector.computeIpv4TcpFlowKey(packet, ihl)
        pending[key] = PendingClientHello(
            buf = buf,
            size = copyLen,
            expectedNextSeq = (tcpSeq + payloadLen.toLong()) and 0xFFFFFFFFL,
            segments = 1,
            createdAtMs = nowMs,
            expectedRecordBytes = expectedRecordBytes.coerceAtMost(maxBufferBytes),
        )
        hasEntries = true
        return null
    }

    private fun evictIfNeeded(nowMs: Long) {
        if (pending.size < maxFlows) return
        val iter = pending.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (nowMs - e.value.createdAtMs > entryTtlMs) {
                iter.remove()
            }
        }
        if (pending.size >= maxFlows) {
            var oldestKey: Long? = null
            var oldestTs = Long.MAX_VALUE
            for ((k, v) in pending) {
                if (v.createdAtMs < oldestTs) {
                    oldestTs = v.createdAtMs
                    oldestKey = k
                }
            }
            if (oldestKey != null) {
                pending.remove(oldestKey)
            }
        }
    }

    fun clear() {
        pending.clear()
        hasEntries = false
    }

    private fun readUint32(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
}
