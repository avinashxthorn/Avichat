package com.avichat.app
import java.nio.ByteBuffer
import java.nio.ByteOrder
object PcmMix {
    fun addSamples(target:ByteBuffer,playback:ShortArray,count:Int,gain:Float){
        val dst=target.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        for(i in 0 until minOf(count,playback.size,dst.limit()/2)){
            val mixed=(dst.getShort(i*2).toInt()+(playback[i]*gain).toInt()).coerceIn(-32768,32767)
            dst.putShort(i*2,mixed.toShort())
        }
    }
    fun add(target:ByteBuffer,playback:ByteArray,count:Int,gain:Float){
        val dst=target.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val end=minOf(count,playback.size,dst.limit()) and -2
        var i=0
        while(i<end){
            val sample=((playback[i].toInt() and 255) or (playback[i+1].toInt() shl 8)).toShort().toInt()
            val mixed=(dst.getShort(i).toInt()+(sample*gain).toInt()).coerceIn(-32768,32767)
            dst.putShort(i,mixed.toShort());i+=2
        }
    }
}
