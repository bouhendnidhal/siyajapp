package com.dnsprotection

internal data class DnsQuestion(val name: String, val type: Int, val end: Int)

internal object DnsWire {
  private fun u16(data: ByteArray, at: Int) = ((data[at].toInt() and 255) shl 8) or (data[at + 1].toInt() and 255)

  fun question(data: ByteArray): DnsQuestion? {
    if (data.size < 17 || u16(data, 4) != 1 || data[2].toInt() and 128 != 0) return null
    var pos = 12
    val labels = ArrayList<String>()
    while (pos < data.size) {
      val length = data[pos++].toInt() and 255
      if (length == 0) break
      if (length > 63 || pos + length > data.size || labels.size > 127) return null
      labels.add(String(data, pos, length, Charsets.US_ASCII))
      pos += length
    }
    if (pos + 4 > data.size || labels.isEmpty()) return null
    return DnsQuestion(labels.joinToString("."), u16(data, pos), pos + 4)
  }

  fun error(query: ByteArray, question: DnsQuestion, code: Int): ByteArray {
    val answer = query.copyOf(question.end)
    answer[2] = ((query[2].toInt() and 1) or 0x80).toByte()
    answer[3] = (0x80 or (code and 15)).toByte()
    for (i in 6..11) answer[i] = 0
    return answer
  }
}
