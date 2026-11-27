package com.avichat.app
import org.junit.Test
import org.junit.Assert.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class MediaTests{
    private val sdp="v=0\r\na=fingerprint:sha-256 ABCD\r\na=candidate:1 1 udp 1 127.0.0.1 12345 typ host\r\n"
    @Test fun roundTrip(){val id=UUID.randomUUID().toString();val code=Pairing.encode("offer",id,sdp);assertEquals(Pairing.Code("offer",id,sdp),Pairing.decode(code,"offer"));assertEquals(sdp,Pairing.decode(code.chunked(20).joinToString("\n"),"offer").sdp)}
    @Test fun invalidCodes(){
        for(code in listOf("", "AV3.bad", "x".repeat(150001), Pairing.encode("answer",UUID.randomUUID().toString(),sdp), Pairing.encode("offer","bad",sdp), Pairing.encode("offer",UUID.randomUUID().toString(),"v=0"))){
            assertTrue(runCatching{Pairing.decode(code,"offer")}.isFailure)
        }
    }
    @Test fun directBufferClips(){
        val target=ByteBuffer.allocateDirect(6).order(ByteOrder.LITTLE_ENDIAN)
        target.putShort(0,30000.toShort());target.putShort(2,(-30000).toShort());target.putShort(4,123.toShort())
        val src=ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putShort(20000.toShort()).putShort((-20000).toShort()).array()
        target.position(2);PcmMix.add(target,src,4,1f)
        assertEquals(32767,target.getShort(0).toInt());assertEquals(-32768,target.getShort(2).toInt());assertEquals(123,target.getShort(4).toInt());assertEquals(2,target.position())
    }
    @Test fun shortArrayMixer(){val target=ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN);target.putShort(0,30000.toShort());target.putShort(2,(-100).toShort());PcmMix.addSamples(target,shortArrayOf(20000,-200),2,0.5f);assertEquals(32767,target.getShort(0).toInt());assertEquals(-200,target.getShort(2).toInt())}
    @Test fun partialAudio(){val target=ByteBuffer.allocateDirect(4).order(ByteOrder.LITTLE_ENDIAN);target.putShort(0,100.toShort());target.putShort(2,200.toShort());PcmMix.add(target,byteArrayOf(100,0,50),3,0.5f);assertEquals(150,target.getShort(0).toInt());assertEquals(200,target.getShort(2).toInt())}
}
