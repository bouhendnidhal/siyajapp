package com.dnsprotection

internal data class DnsPacket(val query: ByteArray, val reply: (ByteArray) -> ByteArray?)

internal object IpPacket {
  private fun u16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)
  private fun put16(b: ByteArray, i: Int, value: Int) { b[i] = (value ushr 8).toByte(); b[i + 1] = value.toByte() }
  private fun checksum(b: ByteArray, start: Int, length: Int, seed: Long = 0): Int {
    var sum = seed
    var i = start
    while (i + 1 < start + length) { sum += u16(b, i); i += 2 }
    if (i < start + length) sum += (b[i].toInt() and 255) shl 8
    while (sum ushr 16 != 0L) sum = (sum and 65535) + (sum ushr 16)
    return sum.toInt().inv() and 65535
  }

  fun decode(packet: ByteArray, size: Int): DnsPacket? {
    if (size < 48) return null
    val v = (packet[0].toInt() ushr 4) and 15
    val header: Int
    val addressLength: Int
    val total: Int
    if (v == 4) {
      header = (packet[0].toInt() and 15) * 4
      if (header < 20 || size < header + 8 || packet[9].toInt() and 255 != 17 || u16(packet, 6) and 0x3fff != 0) return null
      total = u16(packet, 2)
      addressLength = 4
    } else if (v == 6) {
      header = 40
      if (packet[6].toInt() and 255 != 17) return null
      total = 40 + u16(packet, 4)
      addressLength = 16
    } else return null
    if (total > size || total < header + 8 || u16(packet, header + 2) != 53) return null
    val udpLength = u16(packet, header + 4)
    if (udpLength < 8 || header + udpLength > total) return null
    val query = packet.copyOfRange(header + 8, header + udpLength)
    val source = packet.copyOfRange(if (v == 4) 12 else 8, (if (v == 4) 12 else 8) + addressLength)
    val destination = packet.copyOfRange(if (v == 4) 16 else 24, (if (v == 4) 16 else 24) + addressLength)
    val sourcePort = u16(packet, header)
    return DnsPacket(query) { response ->
      if (response.size + header + 8 > 32767) null else {
        val out = ByteArray(header + 8 + response.size)
        if (v == 4) {
          System.arraycopy(packet, 0, out, 0, header)
          put16(out, 2, out.size); put16(out, 6, 0); out[8] = 64; put16(out, 10, 0)
          System.arraycopy(destination, 0, out, 12, 4)
          System.arraycopy(source, 0, out, 16, 4)
          put16(out, 10, checksum(out, 0, header))
        } else {
          System.arraycopy(packet, 0, out, 0, 40)
          put16(out, 4, out.size - 40); out[7] = 64
          System.arraycopy(destination, 0, out, 8, 16)
          System.arraycopy(source, 0, out, 24, 16)
        }
        put16(out, header, 53); put16(out, header + 2, sourcePort)
        put16(out, header + 4, response.size + 8)
        System.arraycopy(response, 0, out, header + 8, response.size)
        var seed = (response.size + 8 + 17).toLong()
        for (i in source.indices step 2) seed += ((destination[i].toInt() and 255) shl 8) or (destination[i + 1].toInt() and 255)
        for (i in destination.indices step 2) seed += ((source[i].toInt() and 255) shl 8) or (source[i + 1].toInt() and 255)
        val sum = checksum(out, header, response.size + 8, seed)
        put16(out, header + 6, if (sum == 0) 65535 else sum)
        out
      }
    }
  }
}
