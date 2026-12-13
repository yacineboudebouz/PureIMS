package com.akatsa.pureims

import com.akatsa.pureims.domain.BrokerContract
import com.akatsa.pureims.domain.Feature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrokerContractTest {

    @Test
    fun decodeQuery_parsesImsAndFeatures() {
        val output = """
            IMS:0:true
            FEAT:0:volte:true
            FEAT:0:vowifi:false
            IMS:1:false
            FEAT:1:vonr:true
            some unrelated log line
        """.trimIndent()

        val queries = BrokerContract.decodeQuery(output)

        assertEquals(2, queries.size)
        val slot0 = queries.first { it.slot == 0 }
        assertTrue(slot0.imsRegistered)
        assertEquals(true, slot0.effective[Feature.VOLTE])
        assertEquals(false, slot0.effective[Feature.VOWIFI])

        val slot1 = queries.first { it.slot == 1 }
        assertFalse(slot1.imsRegistered)
        assertEquals(true, slot1.effective[Feature.VONR])
    }

    @Test
    fun decodeQuery_emptyOutputIsEmpty() {
        assertTrue(BrokerContract.decodeQuery("").isEmpty())
        assertTrue(BrokerContract.decodeQuery("noise only\nmore noise").isEmpty())
    }

    @Test
    fun encode_then_decode_roundTrips() {
        val encoded = BrokerContract.encodeFeature(0, Feature.VOLTE, true) + "\n" +
            BrokerContract.encodeIms(0, false)

        val query = BrokerContract.decodeQuery(encoded).single()

        assertEquals(0, query.slot)
        assertFalse(query.imsRegistered)
        assertEquals(true, query.effective[Feature.VOLTE])
    }
}
