package com.avichat.app

import android.Manifest
import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Called on WebRTC audio thread, externally serialized with close(). No blocking reads. */
class PlaybackMixer(private val projection:MediaProjection,private val report:(String)->Unit){
    private var record:AudioRecord?=null
    private var scratch=ShortArray(0)
    private var attempted=false
    private var closed=false
    private var currentRate=0
    private var currentChannels=0
    private var readErrors=0
    @SuppressLint("MissingPermission")
    private fun open(rate:Int,channels:Int):Boolean {
        var candidate:AudioRecord?=null
        try{
            val mask=if(channels==1)AudioFormat.CHANNEL_IN_MONO else AudioFormat.CHANNEL_IN_STEREO
            val min=AudioRecord.getMinBufferSize(rate,mask,AudioFormat.ENCODING_PCM_16BIT)
            require(min>0)
            val config=AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
            candidate=AudioRecord.Builder().setAudioPlaybackCaptureConfig(config)
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build())
                .setBufferSizeInBytes(maxOf(min*2,rate*channels*2/20)).build()
            check(candidate.state==AudioRecord.STATE_INITIALIZED)
            candidate.startRecording()
            check(candidate.recordingState==AudioRecord.RECORDSTATE_RECORDING)
            record=candidate;currentRate=rate;currentChannels=channels;readErrors=0
            return true
        }catch(e:Exception){runCatching{candidate?.release()};report("Playback audio could not start. Voice remains available.");return false}
    }
    fun mix(buffer:ByteBuffer,format:Int,channels:Int,rate:Int,bytes:Int){
        if(closed)return
        if((format!=AudioFormat.ENCODING_PCM_16BIT&&format!=AudioFormat.ENCODING_DEFAULT)||channels !in 1..2||rate !in 8000..192000||bytes<=0||bytes>buffer.capacity())return
        if(record!=null&&(rate!=currentRate||channels!=currentChannels)){releaseRecord();attempted=false}
        if(!attempted){attempted=true;if(!open(rate,channels))return}
        val source=record?:return
        try{
            val samples=bytes/2
            if(scratch.size<samples)scratch=ShortArray(samples)
            val count=source.read(scratch,0,samples,AudioRecord.READ_NON_BLOCKING)
            if(count>0){readErrors=0;PcmMix.addSamples(buffer,scratch,minOf(count,samples),0.55f)}
            else if(count<0&&++readErrors>=3){releaseRecord();report("Playback audio stopped. Stop and restart screen sharing to retry.")}
        }catch(e:Exception){releaseRecord();report("Playback audio unavailable. Voice remains connected.")}
    }
    private fun releaseRecord(){val old=record;record=null;runCatching{old?.stop()};runCatching{old?.release()}}
    fun close(){closed=true;releaseRecord();scratch=ShortArray(0)}
}
