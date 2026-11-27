package com.dnsprotection

import org.junit.Assert.*
import org.junit.Test

class DnsEngineTest {
  private val query = byteArrayOf(
    0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0,
    7, 101, 120, 97, 109, 112, 108, 101, 3, 99, 111, 109, 0,
    0, 1, 0, 1,
  )

  @Test fun blockedResponseIsNxdomain() {
    val question = DnsWire.question(query)!!
    assertEquals("example.com", question.name)
    val response = DnsWire.error(query, question, 3)
    assertEquals(0x83, response[3].toInt() and 255)
    assertEquals(query.size, response.size)
  }

  @Test fun ipv4DnsReplySwapsAddressesAndPorts() {
    val packet = ByteArray(20 + 8 + query.size)
    packet[0] = 0x45
    packet[2] = (packet.size ushr 8).toByte()
    packet[3] = packet.size.toByte()
    packet[8] = 64; packet[9] = 17
    packet[12] = 10; packet[13] = 111; packet[15] = 2
    packet[16] = 10; packet[17] = 111; packet[19] = 1
    packet[20] = 0x30; packet[21] = 0x39
    packet[23] = 53
    packet[24] = ((query.size + 8) ushr 8).toByte()
    packet[25] = (query.size + 8).toByte()
    System.arraycopy(query, 0, packet, 28, query.size)
    val parsed = IpPacket.decode(packet, packet.size)!!
    val reply = parsed.reply(DnsWire.error(query, DnsWire.question(query)!!, 3))!!
    assertEquals(1, reply[15].toInt())
    assertEquals(2, reply[19].toInt())
    assertEquals(53, reply[21].toInt())
    assertEquals(0x30, reply[22].toInt() and 255)
    assertEquals(0x39, reply[23].toInt() and 255)
  }

  @Test fun ipv6DnsReplySwapsAddressesAndPorts() {
    val packet = ByteArray(40 + 8 + query.size)
    packet[0] = 0x60
    packet[4] = ((query.size + 8) ushr 8).toByte()
    packet[5] = (query.size + 8).toByte()
    packet[6] = 17; packet[7] = 64
    packet[8] = 0xfd.toByte(); packet[23] = 2
    packet[24] = 0xfd.toByte(); packet[39] = 1
    packet[40] = 0x30; packet[41] = 0x39
    packet[43] = 53
    packet[44] = ((query.size + 8) ushr 8).toByte()
    packet[45] = (query.size + 8).toByte()
    System.arraycopy(query, 0, packet, 48, query.size)

    val parsed = IpPacket.decode(packet, packet.size)!!
    val reply = parsed.reply(DnsWire.error(query, DnsWire.question(query)!!, 3))!!
    assertEquals(0xfd, reply[8].toInt() and 255)
    assertEquals(1, reply[23].toInt())
    assertEquals(2, reply[39].toInt())
    assertEquals(53, reply[41].toInt())
    assertEquals(0x30, reply[42].toInt() and 255)
    assertEquals(0x39, reply[43].toInt() and 255)
    assertTrue((reply[46].toInt() and 255) != 0 || (reply[47].toInt() and 255) != 0)
  }

  @Test fun malformedQueryIsRejected() {
    assertNull(DnsWire.question(query.copyOf(15)))
    assertNull(DomainClassifier.normalize("https://example.com"))
  }

  @Test fun onlyDangerousNonAdultCategoriesCanBeBypassed() {
    assertFalse(Risk.ADULT.canBypass)
    assertFalse(Risk.SUSPICIOUS.canBypass)
    assertFalse(Risk.UNKNOWN.canBypass)
    assertTrue(Risk.PHISHING.canBypass)
    assertTrue(Risk.MALWARE.canBypass)
  }
}
