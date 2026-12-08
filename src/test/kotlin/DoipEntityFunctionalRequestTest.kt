import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isBetween
import kotlinx.coroutines.runBlocking
import library.DoipTcpDiagMessage
import library.OutputChannel
import org.junit.jupiter.api.Test
import java.util.Collections
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

class DoipEntityFunctionalRequestTest {
    private class RecordingOutputChannel : OutputChannel {
        val messages: MutableList<ByteArray> = Collections.synchronizedList(mutableListOf())

        override suspend fun writeFully(data: ByteArray) {
            messages.add(data)
        }

        override suspend fun flush() {
        }
    }

    @Test
    fun `test functional request delays don't add up`() {
        val ecuAddresses = listOf<Short>(0x1001, 0x1002, 0x1003, 0x1004)
        val entity = SimDoipEntity(
            DoipEntityData(name = "GW").also { gw ->
                gw.logicalAddress = 0x1000
                gw.functionalAddress = 0x0FFF
                ecuAddresses.forEach { address ->
                    gw.ecu("ECU$address") {
                        logicalAddress = address
                        functionalAddress = 0x0FFF
                        request("3E 00") { ack() }
                        responseDelay = { _, _ -> 200.milliseconds }
                    }
                }
            }
        )
        entity.start()

        val output = RecordingOutputChannel()
        val start = System.nanoTime()
        runBlocking {
            entity.onIncomingDiagMessage(DoipTcpDiagMessage(0x0E00, 0x0FFF, byteArrayOf(0x3E, 0x00)), output)
        }
        val elapsed = (System.nanoTime() - start).nanoseconds

        assertThat(elapsed).isBetween(200.milliseconds, 400.milliseconds)

        val responders = output.messages.map { DoipTcpDiagMessageSource.of(it) }
        assertThat(responders).containsExactlyInAnyOrder(0x1000.toShort(), *ecuAddresses.toTypedArray())
    }

    private object DoipTcpDiagMessageSource {
        fun of(message: ByteArray): Short =
            ((message[8].toInt() and 0xFF shl 8) or (message[9].toInt() and 0xFF)).toShort()
    }
}
