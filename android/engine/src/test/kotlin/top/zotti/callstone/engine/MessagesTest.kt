package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.zotti.callstone.engine.Message.State
import top.zotti.callstone.engine.protocol.Packet

class MessagesTest {
    private val messages = Messages()
    private val minute = 60_000L

    private fun hear(line: String, now: Long = 0) = messages.hear(Packet.parseTnc2(line.toByteArray())!!, "N0CALL-7", now)

    private fun all() = messages.changes(0).messages

    @Test
    fun `keeps a message for this station and answers`() {
        val heard = hear("N1CALL>APRS,qAC,T2TEST::N0CALL-7 :Hello{12")!!
        assertEquals("ack12", heard.answer)
        assertEquals("Hello", heard.message!!.text)
        assertEquals(State.UNREAD, heard.message!!.state)
        messages.read("N1CALL")
        assertEquals(State.READ, all().single().state)
    }

    @Test
    fun `ignores messages for others, also with another SSID`() {
        assertNull(hear("N1CALL>APRS::N0CALL   :Hello{12"))
        assertNull(hear("N1CALL>APRS::N2CALL   :Hello{12"))
        assertNull(hear("N1CALL>APRS:>N0CALL-7"))
    }

    @Test
    fun `answers each copy and keeps one`() {
        hear("N1CALL>APRS::N0CALL-7 :Hello{12", 0)
        val copy = hear("N1CALL>APRS::N0CALL-7 :Hello{12", 5 * minute)!!
        assertNull(copy.message)
        assertEquals("ack12", copy.answer)
        // Radios start counting again from 1.
        assertEquals("Hello", hear("N1CALL>APRS::N0CALL-7 :Hello{12", 90 * minute)!!.message!!.text)
        assertEquals(2, all().size)
    }

    @Test
    fun `a message without a number wants no answer`() {
        assertNull(hear("N1CALL>APRS::N0CALL-7 :Hello", 0)!!.answer)
        assertNull(hear("N1CALL>APRS::N0CALL-7 :Hello", 1000)!!.message)
        assertEquals(2, hear("N1CALL>APRS::N0CALL-7 :Hello", 2 * minute).let { all().size })
    }

    @Test
    fun `repeats the number of a reply-ack as it came`() {
        assertEquals("ack4}Kd", hear("N1CALL>APRS::N0CALL-7 :Hello{4}Kd")!!.answer)
    }

    @Test
    fun `reads a message carried by a gateway`() {
        assertEquals("N1CALL", hear("N2CALL-10>APRS:}N1CALL>APRS,TCPIP,N2CALL-10*::N0CALL-7 :Hello{1")!!.message!!.peer)
    }

    @Test
    fun `an acknowledgement closes the message it names`() {
        val first = messages.write("N1CALL", "One", 0)
        val second = messages.write("N1CALL", "Two", 0)
        assertNotEquals(first.number, second.number)
        messages.sent(first.id, 0)
        messages.sent(second.id, 0)
        hear("N2CALL>APRS::N0CALL-7 :ack${first.number}")
        assertEquals(listOf(State.SENT, State.SENT), all().map { it.state })
        hear("N1CALL>APRS::N0CALL-7 :ack${first.number}")
        hear("N1CALL>APRS::N0CALL-7 :rej${second.number}")
        assertEquals(listOf(State.DELIVERED, State.REJECTED), all().sortedBy { it.id }.map { it.state })
        assertTrue(messages.due(60 * minute).isEmpty())
    }

    @Test
    fun `repeats with longer waits, then gives up`() {
        val id = messages.write("N1CALL", "Hello", 0).id
        val sent = mutableListOf<Long>()
        for (second in 0L..3600) if (messages.due(second * 1000).isNotEmpty()) {
            messages.sent(id, second * 1000)
            sent += second
        }
        assertEquals(listOf(0L, 30, 90, 210, 450, 930), sent)
        assertEquals(State.UNANSWERED, all().single().state)
        // The answer can still arrive.
        hear("N1CALL>APRS::N0CALL-7 :ack${all().single().number}")
        assertEquals(State.DELIVERED, all().single().state)
    }

    @Test
    fun `a message that never left expires, and the user can send it again`() {
        val message = messages.write("N1CALL", "Hello", 0)
        assertEquals(1, messages.due(59 * minute).size)
        assertTrue(messages.due(60 * minute).isEmpty())
        assertEquals(State.EXPIRED, all().single().state)
        messages.retry(message.id, 70 * minute)
        assertEquals(message.number, messages.due(71 * minute).single().number)
    }

    @Test
    fun `starts from saved messages`() {
        messages.write("N1CALL", "One", 0)
        messages.write("N2CALL", "Two", 0)
        val restarted = Messages(all())
        restarted.delete("N1CALL")
        assertEquals(3L, restarted.write("N3CALL", "Three", 0).id)
        assertEquals(listOf("N2CALL", "N3CALL"), restarted.due(0).map { it.peer })
    }

    @Test
    fun `refuses what does not fit in a packet`() {
        for (to in listOf("", "n1call", "N1CALL-100", "N1 CALL")) {
            assertThrows(to, IllegalArgumentException::class.java) { messages.write(to, "Hello", 0) }
        }
        for (text in listOf(" ", "a".repeat(68), "è".repeat(34), "a{1", "a\r\nN1CALL>APRS:x")) {
            assertThrows(text, IllegalArgumentException::class.java) { messages.write("N1CALL", text, 0) }
        }
        messages.write("N1CALL", "è".repeat(33), 0)
    }
}
