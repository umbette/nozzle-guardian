package com.umbette.nozzleguardian.engine

import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

data class SnmpResponse(
    val requestId: Int,
    val errorStatus: Int,
    val oid: String,
    val value: Any?,
)

data class SnmpPrinterTelemetry(
    val reachable: Boolean = false,
    val totalPages: Int? = null,
    val markers: List<MarkerSupply> = emptyList(),
)

/** Epson private "@BDC ST2" status: colour/mono page counters and per-ink levels (-2 = no sensor). */
data class EpsonStatus(
    val colorPages: Int? = null,
    val monochromePages: Int? = null,
    val inks: List<MarkerSupply> = emptyList(),
    val raw: ByteArray = ByteArray(0),
    /** Field 0x37, one entry per waste counter: 0 not full, 1 near full, 2 full. */
    val wasteStates: List<Int> = emptyList(),
    /** Field 0x02 error 0x10: waste ink pad counter overflow (the printer has stopped). */
    val wasteOverflow: Boolean = false,
)

/** Read-only EEPROM location of one Epson waste counter (little-endian bytes, value / divider = %). */
class EpsonWasteCounter(val name: String, val addresses: IntArray, val divider: Double)

class EpsonWasteProfile(
    val name: String,
    val readKey0: Int,
    val readKey1: Int,
    val counters: List<EpsonWasteCounter>,
    val aliases: List<String>,
)

class EpsonEepromLockedException : Exception("EEPROM access refused by the firmware")

/** Brother brInfo* blocks: page counters and ink/toner levels (mapping not yet tester-verified). */
data class BrotherStatus(
    val colorPages: Int? = null,
    val monochromePages: Int? = null,
    val inks: List<MarkerSupply> = emptyList(),
    val rawCounter: ByteArray = ByteArray(0),
    val rawMaintenance: ByteArray = ByteArray(0),
)

/**
 * Pure-Kotlin RFC 1157 / RFC 3805 ASN.1 BER SNMPv1 codec & UDP client for Printer-MIB telemetry.
 */
object SnmpCodec {
    const val OID_PRT_MARKER_LIFE_COUNT_PREFIX = "1.3.6.1.2.1.43.10.2.1.4"
    const val OID_PRT_MARKER_SUPPLIES_WALK_START = "1.3.6.1.2.1.43.11.1.1.5"
    const val OID_PRT_MARKER_SUPPLIES_START = "1.3.6.1.2.1.43.11.1.1.6"
    const val OID_PRT_MARKER_SUPPLIES_TYPE = "1.3.6.1.2.1.43.11.1.1.5."
    const val OID_PRT_MARKER_SUPPLIES_DESC = "1.3.6.1.2.1.43.11.1.1.6."
    const val OID_PRT_MARKER_SUPPLIES_UNIT = "1.3.6.1.2.1.43.11.1.1.7."
    const val OID_PRT_MARKER_SUPPLIES_MAX = "1.3.6.1.2.1.43.11.1.1.8."
    const val OID_PRT_MARKER_SUPPLIES_LEVEL = "1.3.6.1.2.1.43.11.1.1.9."

    private const val SUPPLY_UNIT_PERCENT = 19

    const val SNMP_GET_REQUEST = 0xA0
    const val SNMP_GET_NEXT_REQUEST = 0xA1

    private fun encodeBerLength(length: Int): ByteArray {
        if (length < 0x80) return byteArrayOf(length.toByte())
        val chunks = mutableListOf<Byte>()
        var n = length
        while (n > 0) {
            chunks.add((n and 0xFF).toByte())
            n = n ushr 8
        }
        chunks.reverse()
        val out = ByteArray(chunks.size + 1)
        out[0] = (0x80 or chunks.size).toByte()
        chunks.forEachIndexed { idx, b -> out[idx + 1] = b }
        return out
    }

    private fun encodeTlv(tag: Int, value: ByteArray): ByteArray {
        val lenBytes = encodeBerLength(value.size)
        val out = ByteArray(1 + lenBytes.size + value.size)
        out[0] = (tag and 0xFF).toByte()
        System.arraycopy(lenBytes, 0, out, 1, lenBytes.size)
        System.arraycopy(value, 0, out, 1 + lenBytes.size, value.size)
        return out
    }

    private fun encodeOid(oidStr: String): ByteArray {
        val parts = oidStr.trim('.').split('.').filter { it.isNotEmpty() }.map { it.toInt() }
        require(parts.size >= 2) { "Invalid OID: $oidStr" }
        val body = ByteArrayOutputStream()
        body.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            if (v == 0) {
                body.write(0)
            } else {
                val sub = mutableListOf<Int>()
                while (v > 0) {
                    sub.add(v and 0x7F)
                    v = v ushr 7
                }
                sub.reverse()
                for (k in 0 until sub.size - 1) body.write(sub[k] or 0x80)
                body.write(sub.last())
            }
        }
        return encodeTlv(0x06, body.toByteArray())
    }

    private fun encodeInt(value: Int): ByteArray {
        if (value == 0) return encodeTlv(0x02, byteArrayOf(0))
        val bytes = mutableListOf<Byte>()
        var v = value
        while (true) {
            val b = (v and 0xFF).toByte()
            bytes.add(b)
            v = v shr 8
            val signBitSet = (b.toInt() and 0x80) != 0
            if ((v == 0 && !signBitSet) || (v == -1 && signBitSet)) break
        }
        bytes.reverse()
        return encodeTlv(0x02, bytes.toByteArray())
    }

    fun buildSnmpV1Request(
        pduTag: Int,
        oid: String,
        community: String = "public",
        requestId: Int = 1,
    ): ByteArray {
        val varbindBody = ByteArrayOutputStream()
        varbindBody.write(encodeOid(oid))
        varbindBody.write(byteArrayOf(0x05, 0x00))
        val varbind = encodeTlv(0x30, varbindBody.toByteArray())
        val varbindList = encodeTlv(0x30, varbind)

        val pduBody = ByteArrayOutputStream()
        pduBody.write(encodeInt(requestId))
        pduBody.write(encodeInt(0))
        pduBody.write(encodeInt(0))
        pduBody.write(varbindList)
        val pdu = encodeTlv(pduTag, pduBody.toByteArray())

        val msgBody = ByteArrayOutputStream()
        msgBody.write(encodeInt(0))
        msgBody.write(encodeTlv(0x04, community.toByteArray(Charsets.US_ASCII)))
        msgBody.write(pdu)
        return encodeTlv(0x30, msgBody.toByteArray())
    }

    private data class Tlv(val tag: Int, val value: ByteArray, val nextPos: Int)

    private fun readTlv(buf: ByteArray, offset: Int): Tlv? {
        if (offset + 2 > buf.size) return null
        val tag = buf[offset].toInt() and 0xFF
        val lenByte = buf[offset + 1].toInt() and 0xFF
        var pos = offset + 2
        val length = if (lenByte < 0x80) {
            lenByte
        } else {
            val numOctets = lenByte and 0x7F
            if (numOctets == 0 || pos + numOctets > buf.size) return null
            var len = 0
            for (k in 0 until numOctets) {
                len = (len shl 8) or (buf[pos + k].toInt() and 0xFF)
            }
            pos += numOctets
            len
        }
        if (pos + length > buf.size) return null
        return Tlv(tag, buf.copyOfRange(pos, pos + length), pos + length)
    }

    private fun decodeSignedInt(raw: ByteArray): Int {
        if (raw.isEmpty()) return 0
        var acc = if ((raw[0].toInt() and 0x80) != 0) -1 else 0
        for (b in raw) {
            acc = (acc shl 8) or (b.toInt() and 0xFF)
        }
        return acc
    }

    private fun decodeUnsignedLongAsInt(raw: ByteArray): Int {
        var acc = 0L
        for (b in raw) {
            acc = (acc shl 8) or (b.toLong() and 0xFFL)
        }
        return acc.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
    }

    private fun decodeOid(raw: ByteArray): String {
        if (raw.isEmpty()) return ""
        val first = raw[0].toInt() and 0xFF
        val parts = mutableListOf(first / 40, first % 40)
        var acc = 0
        for (i in 1 until raw.size) {
            val b = raw[i].toInt() and 0xFF
            acc = (acc shl 7) or (b and 0x7F)
            if ((b and 0x80) == 0) {
                parts.add(acc)
                acc = 0
            }
        }
        return parts.joinToString(".")
    }

    private fun decodeValue(tag: Int, raw: ByteArray): Any? = when (tag) {
        0x02 -> decodeSignedInt(raw)
        0x41, 0x42, 0x43 -> decodeUnsignedLongAsInt(raw)
        0x04 -> String(raw, Charsets.UTF_8).trim('\u0000', ' ')
        0x06 -> decodeOid(raw)
        0x05 -> null
        else -> raw
    }

    fun parseSnmpV1Response(packet: ByteArray): SnmpResponse? {
        val outer = readTlv(packet, 0) ?: return null
        if (outer.tag != 0x30) return null
        val ver = readTlv(outer.value, 0) ?: return null
        val comm = readTlv(outer.value, ver.nextPos) ?: return null
        val pdu = readTlv(outer.value, comm.nextPos) ?: return null
        if (pdu.tag != 0xA2) return null

        val pbuf = pdu.value
        val req = readTlv(pbuf, 0) ?: return null
        val err = readTlv(pbuf, req.nextPos) ?: return null
        val errIdx = readTlv(pbuf, err.nextPos) ?: return null
        val vbl = readTlv(pbuf, errIdx.nextPos) ?: return null
        if (vbl.tag != 0x30) return null
        val vb = readTlv(vbl.value, 0) ?: return null
        if (vb.tag != 0x30) return null
        val oidTlv = readTlv(vb.value, 0) ?: return null
        if (oidTlv.tag != 0x06) return null
        val valTlv = readTlv(vb.value, oidTlv.nextPos) ?: return null

        return SnmpResponse(
            requestId = decodeSignedInt(req.value),
            errorStatus = decodeUnsignedLongAsInt(err.value),
            oid = decodeOid(oidTlv.value),
            value = decodeValue(valTlv.tag, valTlv.value),
        )
    }

    fun inferMarkerColorHex(name: String): String {
        val low = name.lowercase().trim()
        return when {
            "light cyan" in low || low == "lc" -> "#67e8f9"
            "light magenta" in low || low == "lm" -> "#f472b6"
            "tri-color" in low || "tricolor" in low -> "#06b6d4"
            "cyan" in low || "ciano" in low || low == "c" -> "#00b7eb"
            "magenta" in low || low == "m" -> "#ff0090"
            "yellow" in low || "giallo" in low || low == "y" -> "#ffd700"
            "gray" in low || "grey" in low || "grigio" in low || low == "gy" -> "#94a3b8"
            "photo black" in low || "nero foto" in low || low == "pb" -> "#111827"
            "black" in low || "nero" in low || low == "bk" || low == "mb" || low == "k" -> "#1a1a1a"
            else -> ""
        }
    }

    fun mapSupplyType(code: Int?): String = when (code) {
        3 -> "toner"
        4 -> "waste-toner"
        5 -> "ink"
        6 -> "ink-cartridge"
        9 -> "opc"
        10 -> "developer"
        14 -> "fuser"
        15 -> "waste-ink"
        20 -> "transfer-unit"
        21 -> "ink-bottle"
        22 -> "cleaner-unit"
        else -> "ink"
    }

    /**
     * Converts RFC 3805 raw level + maxCapacity + supplyUnit into 0..100%.
     * Returns -2 when the printer does not provide reliable percentage bounds.
     */
    fun calculateReliablePercent(rawLevel: Int, maxCap: Int, supplyUnit: Int? = null): Int {
        if (rawLevel < 0) return rawLevel
        if (maxCap > 0) {
            if (rawLevel > maxCap) return -2
            return ((rawLevel.toLong() * 100L) / maxCap.toLong()).toInt().coerceIn(0, 100)
        }
        if (supplyUnit == SUPPLY_UNIT_PERCENT && rawLevel in 0..100) {
            return rawLevel
        }
        return -2
    }

    fun queryPrinterTelemetry(
        host: String,
        port: Int = 161,
        community: String = "public",
        timeoutMs: Int = 1200,
    ): SnmpPrinterTelemetry {
        if (host.isBlank()) return SnmpPrinterTelemetry()
        return try {
            val address = InetAddress.getByName(host)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                fun exchange(oid: String, reqId: Int): SnmpResponse? {
                    val pktBytes = buildSnmpV1Request(SNMP_GET_NEXT_REQUEST, oid, community, reqId)
                    val packet = DatagramPacket(pktBytes, pktBytes.size, address, port)
                    repeat(2) {
                        socket.send(packet)
                        val rxBuf = ByteArray(2048)
                        val rxPkt = DatagramPacket(rxBuf, rxBuf.size)
                        try {
                            socket.receive(rxPkt)
                            val parsed = parseSnmpV1Response(rxPkt.data.copyOf(rxPkt.length))
                            if (parsed != null && parsed.requestId == reqId) return parsed
                        } catch (_: Exception) {
                        }
                    }
                    return null
                }

                var reqId = 1
                val life = exchange(OID_PRT_MARKER_LIFE_COUNT_PREFIX, reqId++)
                val totalPages = if (
                    life != null &&
                    life.errorStatus == 0 &&
                    life.oid.startsWith("$OID_PRT_MARKER_LIFE_COUNT_PREFIX.") &&
                    life.value is Int &&
                    life.value >= 0
                ) life.value else null

                val supplyTypes = linkedMapOf<String, Int>()
                val descs = linkedMapOf<String, String>()
                val units = linkedMapOf<String, Int>()
                val maxCaps = linkedMapOf<String, Int>()
                val levels = linkedMapOf<String, Int>()
                var curOid = OID_PRT_MARKER_SUPPLIES_WALK_START
                for (step in 0 until 64) {
                    val nxt = exchange(curOid, reqId++) ?: break
                    if (nxt.errorStatus != 0 || !nxt.oid.startsWith("1.3.6.1.2.1.43.11.1.1.")) break
                    val suffixCol = nxt.oid.removePrefix("1.3.6.1.2.1.43.11.1.1.").substringBefore('.').toIntOrNull()
                    if (suffixCol == null || suffixCol > 9) break
                    when {
                        nxt.oid.startsWith(OID_PRT_MARKER_SUPPLIES_TYPE) && nxt.value is Int ->
                            supplyTypes[nxt.oid.removePrefix(OID_PRT_MARKER_SUPPLIES_TYPE)] = nxt.value
                        nxt.oid.startsWith(OID_PRT_MARKER_SUPPLIES_DESC) && nxt.value is String ->
                            descs[nxt.oid.removePrefix(OID_PRT_MARKER_SUPPLIES_DESC)] = nxt.value
                        nxt.oid.startsWith(OID_PRT_MARKER_SUPPLIES_UNIT) && nxt.value is Int ->
                            units[nxt.oid.removePrefix(OID_PRT_MARKER_SUPPLIES_UNIT)] = nxt.value
                        nxt.oid.startsWith(OID_PRT_MARKER_SUPPLIES_MAX) && nxt.value is Int ->
                            maxCaps[nxt.oid.removePrefix(OID_PRT_MARKER_SUPPLIES_MAX)] = nxt.value
                        nxt.oid.startsWith(OID_PRT_MARKER_SUPPLIES_LEVEL) && nxt.value is Int ->
                            levels[nxt.oid.removePrefix(OID_PRT_MARKER_SUPPLIES_LEVEL)] = nxt.value
                    }
                    if (nxt.oid == curOid) break
                    curOid = nxt.oid
                }

                if (life == null && descs.isEmpty() && levels.isEmpty()) {
                    return SnmpPrinterTelemetry()
                }

                val markers = descs.entries
                    .sortedBy { it.key.split('.').firstOrNull()?.toIntOrNull() ?: 0 }
                    .map { (idx, name) ->
                        val rawLvl = levels[idx] ?: -2
                        val maxCap = maxCaps[idx] ?: -2
                        val unit = units[idx]
                        val pct = calculateReliablePercent(rawLvl, maxCap, unit)
                        MarkerSupply(
                            name = name,
                            level = pct,
                            type = mapSupplyType(supplyTypes[idx]),
                            colorHex = inferMarkerColorHex(name),
                        )
                    }

                SnmpPrinterTelemetry(reachable = true, totalPages = totalPages, markers = markers)
            }
        } catch (_: Exception) {
            SnmpPrinterTelemetry()
        }
    }

    // Epson inkjets answer a GET on this OID with the binary status block their own utilities read
    // (command "st", length 1, 0x01). Read-only. Field 0x36 holds the colour and mono page counters.
    const val EPSON_ST2_OID = "1.3.6.1.4.1.1248.1.2.2.44.1.1.2.1.115.116.1.0.1"
    private val EPSON_HEADER = "@BDC ST2\r\n".toByteArray(Charsets.US_ASCII)
    private val EPSON_INK_COLOURS = mapOf(
        0x00 to ("Black" to "#1a1a1a"),
        0x01 to ("Cyan" to "#00b7eb"),
        0x02 to ("Magenta" to "#ff0090"),
        0x03 to ("Yellow" to "#ffd700"),
        0x04 to ("Light Cyan" to "#7fdbff"),
        0x05 to ("Light Magenta" to "#ff80c8"),
        0x07 to ("Grey" to "#8a8a8a"),
        0x08 to ("Light Black" to "#555555"),
        0x09 to ("Red" to "#e53935"),
        0x0A to ("Blue" to "#1e40af"),
        0x0C to ("Light Grey" to "#bdbdbd"),
        0x0D to ("Orange" to "#ff8f00"),
        0x10 to ("Photo Black" to "#202020"),
    )

    private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun leCounter(raw: ByteArray, start: Int): Int? {
        if (raw.size < start + 4) return null
        var v = 0
        for (k in 3 downTo 0) v = (v shl 8) or (raw[start + k].toInt() and 0xFF)
        return if (v >= 0) v else null
    }

    /** Decodes an Epson "@BDC ST2" block found anywhere inside [payload]; null if there is none. */
    fun parseEpsonSt2(payload: ByteArray): EpsonStatus? {
        val head = indexOf(payload, EPSON_HEADER)
        if (head < 0) return null
        var pos = head + EPSON_HEADER.size
        if (payload.size < pos + 2) return null
        val declared = (payload[pos].toInt() and 0xFF) or ((payload[pos + 1].toInt() and 0xFF) shl 8)
        pos += 2
        val end = minOf(payload.size, pos + declared)
        var color: Int? = null
        var mono: Int? = null
        val inks = mutableListOf<MarkerSupply>()
        var wasteStates = emptyList<Int>()
        var wasteOverflow = false
        val diag = ByteArrayOutputStream()
        while (pos + 2 <= end) {
            val type = payload[pos].toInt() and 0xFF
            val len = payload[pos + 1].toInt() and 0xFF
            val item = payload.copyOfRange(pos + 2, minOf(payload.size, pos + 2 + len))
            pos += 2 + len
            // Only ink, counter, waste and error fields go into reports: others carry the serial number.
            if (type == 0x0F || type == 0x36 || type == 0x37 || type == 0x02) {
                diag.write(type)
                diag.write(len)
                diag.write(item)
            }
            if (type == 0x0F && item.isNotEmpty()) {
                val step = (item[0].toInt() and 0xFF).takeIf { it > 0 } ?: 3
                var off = 1
                while (off + step <= item.size) {
                    val code = item[off + 1].toInt() and 0xFF
                    val level = item[off + 2].toInt() and 0xFF
                    val (name, hex) = EPSON_INK_COLOURS[code] ?: ("Ink $code" to "")
                    inks += MarkerSupply(name = name, level = if (level <= 100) level else -2, type = "ink", colorHex = hex)
                    off += step
                }
            } else if (type == 0x02 && item.isNotEmpty()) {
                wasteOverflow = item.any { (it.toInt() and 0xFF) == 0x10 }
            } else if (type == 0x37 && item.size >= 2 && (item[0].toInt() == 1 || item[0].toInt() == 2)) {
                val step = item[0].toInt()
                wasteStates = (1 until item.size step step).map { item[it].toInt() and 0xFF }
            } else if (type == 0x36 && item.size >= 16) {
                // [0:4] normal paper, [4:8] page, [8:12] colour, [12:16] mono; -1 = not counted.
                color = leCounter(item, 8)
                mono = leCounter(item, 12)
            }
        }
        return EpsonStatus(
            colorPages = color, monochromePages = mono, inks = inks, raw = diag.toByteArray(),
            wasteStates = wasteStates, wasteOverflow = wasteOverflow,
        )
    }

    // ---- Epson waste ink pads (read-only) ----------------------------------------------------
    // The ST2 block gives a coarse state; the exact percentage sits in the EEPROM, which older
    // firmware lets us *read* with a per-model key. Recent firmware answers ":NA;". Nothing writes.
    private const val EPSON_CTRL_OID = "1.3.6.1.4.1.1248.1.2.2.44.1.1.2.1"
    private val EE_REPLY = Regex("EE:([0-9A-Fa-f]{4})([0-9A-Fa-f]{2})")

    /** Read profile for a model string such as "EPSON ET-2810 Series" (longest matching name wins). */
    fun epsonWasteProfile(makeAndModel: String?): EpsonWasteProfile? {
        if (makeAndModel.isNullOrBlank()) return null
        val text = makeAndModel.uppercase()
        var best: EpsonWasteProfile? = null
        var bestLen = 0
        for (profile in EpsonWasteModels.MODELS.values) {
            for (candidate in listOf(profile.name) + profile.aliases) {
                val c = candidate.uppercase()
                if (c.length > bestLen && Regex("(?<![A-Z0-9])" + Regex.escape(c) + "(?![A-Z0-9])").containsMatchIn(text)) {
                    best = profile
                    bestLen = c.length
                }
            }
        }
        return best
    }

    fun epsonEepromReadOid(address: Int, key0: Int, key1: Int): String {
        val payload = listOf(key0, key1, 0x41, 0xBE, 0xA0, address and 0xFF, address shr 8)
        val cmd = listOf(0x7C, 0x7C, payload.size, 0) + payload
        return EPSON_CTRL_OID + "." + cmd.joinToString(".")
    }

    /** One EEPROM byte from an "||" reply, null if unusable; throws when the firmware refuses access. */
    fun parseEpsonEepromReply(payload: ByteArray, address: Int): Int? {
        val text = String(payload, Charsets.ISO_8859_1)
        val m = EE_REPLY.find(text)
        if (m != null) {
            return if (m.groupValues[1].toInt(16) == address) m.groupValues[2].toInt(16) else null
        }
        if (text.contains(":NA;")) throw EpsonEepromLockedException()
        return null
    }

    fun epsonWastePercentages(profile: EpsonWasteProfile, readByte: (Int) -> Int?): List<WasteInkCounter>? =
        profile.counters.map { counter ->
            var value = 0L
            counter.addresses.withIndex().forEach { (i, a) ->
                val b = readByte(a) ?: return null
                value = value or (b.toLong() shl (8 * i))
            }
            WasteInkCounter(counter.name, Math.round(value / counter.divider * 10.0) / 10.0)
        }

    /** Combines the ST2 state and the EEPROM percentages; null when the printer reports nothing. */
    fun summarizeWaste(st2: EpsonStatus?, counters: List<WasteInkCounter>?, eepromLocked: Boolean = false): WasteInkStatus? {
        val states = st2?.wasteStates.orEmpty()
        val overflow = st2?.wasteOverflow == true
        if (states.isEmpty() && counters.isNullOrEmpty() && !overflow) return null
        val percent = counters?.maxOfOrNull { it.percent }
        val state = when {
            overflow || 2 in states || (percent != null && percent >= 100) -> WasteState.FULL
            1 in states || (percent != null && percent >= 90) -> WasteState.NEAR_FULL
            percent != null && percent >= 75 -> WasteState.ATTENTION
            else -> WasteState.OK
        }
        return WasteInkStatus(state, percent, counters.orEmpty(), fromEeprom = !counters.isNullOrEmpty(), eepromLocked = eepromLocked)
    }

    /** Reads the waste counters in percent: (counters or null, eepromLocked). */
    fun queryEpsonWaste(
        host: String,
        profile: EpsonWasteProfile,
        port: Int = 161,
        community: String = "public",
        timeoutMs: Int = 1500,
    ): Pair<List<WasteInkCounter>?, Boolean> {
        if (host.isBlank()) return null to false
        return try {
            val address = InetAddress.getByName(host)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val cache = HashMap<Int, Int?>()
                val read: (Int) -> Int? = { a ->
                    cache.getOrPut(a) {
                        val pkt = buildSnmpV1Request(SNMP_GET_REQUEST, epsonEepromReadOid(a, profile.readKey0, profile.readKey1), community, 0x4545 + a)
                        socket.send(DatagramPacket(pkt, pkt.size, address, port))
                        val rx = ByteArray(2048)
                        val rxPkt = DatagramPacket(rx, rx.size)
                        socket.receive(rxPkt)
                        parseEpsonEepromReply(extractOctets(rx.copyOf(rxPkt.length)), a)
                    }
                }
                epsonWastePercentages(profile, read) to false
            }
        } catch (_: EpsonEepromLockedException) {
            null to true
        } catch (_: Exception) {
            null to false
        }
    }

    fun queryEpsonStatus(host: String, port: Int = 161, community: String = "public", timeoutMs: Int = 1500): EpsonStatus? {
        if (host.isBlank()) return null
        return try {
            val address = InetAddress.getByName(host)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val pkt = buildSnmpV1Request(SNMP_GET_REQUEST, EPSON_ST2_OID, community, 0x5354)
                repeat(2) {
                    try {
                        socket.send(DatagramPacket(pkt, pkt.size, address, port))
                        val rx = ByteArray(4096)
                        val rxPkt = DatagramPacket(rx, rx.size)
                        socket.receive(rxPkt)
                        parseEpsonSt2(rx.copyOf(rxPkt.length))?.let { return it }
                    } catch (_: Exception) {
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    // Brother keeps counters and consumable levels in OctetString blocks of records
    // <id> <flag 01> <len> <big-endian value>; some firmware splits a value with FF FF FF filler
    // and pads the end with FF FF FF FF. Mapping from public reverse engineering, not yet verified.
    const val BROTHER_COUNTER_OID = "1.3.6.1.4.1.2435.2.3.9.4.2.1.5.5.10.0"
    const val BROTHER_MAINTENANCE_OID = "1.3.6.1.4.1.2435.2.3.9.4.2.1.5.5.8.0"
    private const val BROTHER_MONO_ID = 0x01
    private const val BROTHER_COLOR_ID = 0x02
    private val BROTHER_INKJET_INK_IDS = linkedMapOf(0x6F to "Black", 0x70 to "Cyan", 0x71 to "Magenta", 0x72 to "Yellow")
    private val BROTHER_LASER_TONER_IDS = linkedMapOf(0x81 to "Black", 0x82 to "Cyan", 0x83 to "Magenta", 0x84 to "Yellow")
    private val BROTHER_COLOURS = mapOf("Black" to "#1a1a1a", "Cyan" to "#00b7eb", "Magenta" to "#ff0090", "Yellow" to "#ffd700")

    private fun isFiller(b: ByteArray, at: Int) =
        at + 3 <= b.size && b[at] == 0xFF.toByte() && b[at + 1] == 0xFF.toByte() && b[at + 2] == 0xFF.toByte()

    fun parseBrotherRecords(block: ByteArray): Map<Int, Long> {
        val out = linkedMapOf<Int, Long>()
        var pos = 0
        val n = block.size
        while (pos < n) {
            if (isFiller(block, pos)) {
                pos += 3
                while (pos < n && block[pos] == 0xFF.toByte()) pos++
                continue
            }
            if (pos + 3 > n) break
            val id = block[pos].toInt() and 0xFF
            val flag = block[pos + 1].toInt() and 0xFF
            val len = block[pos + 2].toInt() and 0xFF
            if (flag != 0x01 || len !in listOf(1, 2, 4)) break
            pos += 3
            var value = 0L
            var got = 0
            while (got < len && pos < n) {
                if (got > 0 && isFiller(block, pos) && pos + 3 < n) {
                    pos += 3
                    continue
                }
                value = (value shl 8) or (block[pos].toLong() and 0xFF)
                got++
                pos++
            }
            if (got < len) break
            out[id] = value
        }
        return out
    }

    fun decodeBrotherStatus(counter: ByteArray, maintenance: ByteArray, totalPages: Int?, inkjet: Boolean = true): BrotherStatus {
        val counters = parseBrotherRecords(counter)
        val mono = counters[BROTHER_MONO_ID]?.toInt()
        val color = counters[BROTHER_COLOR_ID]?.toInt()
        // Keep the split only if it adds up to the printer's own total (±2 % for blank/test pages).
        val countersOk = mono != null && color != null &&
            (totalPages == null || kotlin.math.abs((mono + color) - totalPages) <= maxOf(5, totalPages / 50))
        val levels = parseBrotherRecords(maintenance)
        val ids = if (inkjet) BROTHER_INKJET_INK_IDS else BROTHER_LASER_TONER_IDS
        val scale = if (inkjet) 100.0 else 1.0
        val inks = ids.mapNotNull { (id, name) ->
            val pct = levels[id]?.let { it / scale } ?: return@mapNotNull null
            if (pct < 0 || pct > 100) return@mapNotNull null
            MarkerSupply(
                name = "$name ${if (inkjet) "Ink" else "Toner"}",
                level = kotlin.math.round(pct).toInt(),
                type = if (inkjet) "ink" else "toner",
                colorHex = BROTHER_COLOURS.getValue(name),
            )
        }
        return BrotherStatus(
            colorPages = if (countersOk) color else null,
            monochromePages = if (countersOk) mono else null,
            inks = inks,
            rawCounter = counter,
            rawMaintenance = maintenance,
        )
    }

    /** Raw OctetString of a GET reply ([] if absent or not an OctetString). */
    fun extractOctets(packet: ByteArray): ByteArray {
        val outer = readTlv(packet, 0) ?: return ByteArray(0)
        if (outer.tag != 0x30) return ByteArray(0)
        val ver = readTlv(outer.value, 0) ?: return ByteArray(0)
        val comm = readTlv(outer.value, ver.nextPos) ?: return ByteArray(0)
        val pdu = readTlv(outer.value, comm.nextPos) ?: return ByteArray(0)
        if (pdu.tag != 0xA2) return ByteArray(0)
        val req = readTlv(pdu.value, 0) ?: return ByteArray(0)
        val err = readTlv(pdu.value, req.nextPos) ?: return ByteArray(0)
        val errIdx = readTlv(pdu.value, err.nextPos) ?: return ByteArray(0)
        val vbl = readTlv(pdu.value, errIdx.nextPos) ?: return ByteArray(0)
        val vb = readTlv(vbl.value, 0) ?: return ByteArray(0)
        val oid = readTlv(vb.value, 0) ?: return ByteArray(0)
        val v = readTlv(vb.value, oid.nextPos) ?: return ByteArray(0)
        return if (v.tag == 0x04) v.value else ByteArray(0)
    }

    fun queryBrotherStatus(
        host: String,
        totalPages: Int?,
        inkjet: Boolean,
        port: Int = 161,
        community: String = "public",
        timeoutMs: Int = 1500,
    ): BrotherStatus? {
        if (host.isBlank()) return null
        return try {
            val address = InetAddress.getByName(host)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                fun get(oid: String, reqId: Int): ByteArray = try {
                    val pkt = buildSnmpV1Request(SNMP_GET_REQUEST, oid, community, reqId)
                    socket.send(DatagramPacket(pkt, pkt.size, address, port))
                    val rx = ByteArray(4096)
                    val rxPkt = DatagramPacket(rx, rx.size)
                    socket.receive(rxPkt)
                    extractOctets(rx.copyOf(rxPkt.length))
                } catch (_: Exception) {
                    ByteArray(0)
                }
                val counter = get(BROTHER_COUNTER_OID, 0x4252)
                val maint = get(BROTHER_MAINTENANCE_OID, 0x4253)
                if (counter.isEmpty() && maint.isEmpty()) null else decodeBrotherStatus(counter, maint, totalPages, inkjet)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun hex(bytes: ByteArray, max: Int = 300): String =
        bytes.take(max).joinToString("") { "%02x".format(it.toInt() and 0xFF) } + if (bytes.size > max) "…" else ""
}
