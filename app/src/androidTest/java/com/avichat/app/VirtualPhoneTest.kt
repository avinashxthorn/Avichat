package com.avichat.app

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import livekit.org.webrtc.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import androidx.core.content.FileProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class VirtualPhoneTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val context=inst.targetContext
    private val device=UiDevice.getInstance(inst)
    private fun waitText(text:String, timeout:Long=15000):androidx.test.uiautomator.UiObject2 {
        val match=java.util.regex.Pattern.compile("^"+java.util.regex.Pattern.quote(text)+"$",java.util.regex.Pattern.CASE_INSENSITIVE or java.util.regex.Pattern.UNICODE_CASE)
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(SystemClock.elapsedRealtime()<deadline){
            device.findObject(By.text(match))?.let{return it}
            device.findObject(By.desc(match))?.let{return it}
            SystemClock.sleep(200)
        }
        val dump=File(context.cacheDir,"failed-window.xml")
        runCatching{device.dumpWindowHierarchy(dump);android.util.Log.e("AviChatQA",dump.readText().take(18000))}
        throw AssertionError("Screen text not found: "+text+"; foreground="+device.currentPackageName)
    }
    private fun tap(text:String,timeout:Long=15000){
        val node=waitText(text,timeout)
        var clickable:androidx.test.uiautomator.UiObject2?=node
        while(clickable!=null&&!clickable.isClickable)clickable=clickable.parent
        (clickable?:node).click()
        device.waitForIdle()
    }
    @Before fun open(){
        device.pressHome()
        val intent=Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        waitText("AviChat")
    }
    @After fun close(){
        device.pressBack()
        val end=device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("^End$",java.util.regex.Pattern.CASE_INSENSITIVE))),1500)
        end?.click()
        device.pressHome()
    }
    @Test fun homeAndJoinDialog(){
        waitText("New video call")
        tap("Join a call")
        waitText("Open invitation")
        tap("Paste instead")
        waitText("Paste from clipboard")
        device.pressBack()
        device.pressBack()
    }
    @Test fun invitationAndSecondVirtualPeer(){
        tap("New video call")
        tap("Send invitation",60000)
        // Sharing the invitation writes the real app-generated SDP to its private cache.
        val file=File(context.cacheDir,"invitations/AviChat-invitation.avichat")
        val deadline=SystemClock.elapsedRealtime()+10000
        while(!file.exists()&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(200)
        assertTrue("Invitation file generated",file.isFile)
        val code=Pairing.decode(file.readText(),"offer")
        assertTrue(code.sdp.contains("m=video"))
        assertTrue(code.sdp.contains("m=audio"))
        device.pressBack() // dismiss Android share chooser
        val peer=VirtualPeer(context)
        try {
            val answer=peer.answer(code)
            val reply=Pairing.encode("answer",code.session,answer)
            // Same external import path used when a partner shares a reply.
            context.startActivity(Intent(context,MainActivity::class.java).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT,reply)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            tap("Connect")
            assertTrue("Second WebRTC peer connected",peer.connected.await(60,TimeUnit.SECONDS))
            waitText("Watch together",30000)
            assertTrue("Remote peer received actual decoded camera frames",peer.frames.await(30,TimeUnit.SECONDS))
            tap("Mute");waitText("Unmute");tap("Unmute")
            tap("Camera");waitText("Camera off");tap("Camera off")
            tap("End")
            waitText("New video call")
            assertFalse("Invitation file cleared at end of call",file.exists())
        }finally{peer.close()}
    }
    @Test fun partnerJoinsFromInvitationFile(){
        val peer=VirtualPeer(context)
        try{
            val session=UUID.randomUUID().toString()
            val offer=Pairing.encode("offer",session,peer.offer())
            val folder=File(context.cacheDir,"invitations").apply{mkdirs()}
            val invite=File(folder,"partner-invitation.avichat").apply{writeText(offer)}
            val uri=FileProvider.getUriForFile(context,context.packageName+".invites",invite)
            context.startActivity(Intent(context,MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.avichat.invitation")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
            tap("Join")
            tap("Send reply",60000)
            val reply=File(folder,"AviChat-reply.avichat")
            val deadline=SystemClock.elapsedRealtime()+10000
            while(!reply.exists()&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(200)
            assertTrue("Joining phone produced reply",reply.isFile)
            val code=Pairing.decode(reply.readText(),"answer")
            assertEquals("Reply belongs to invitation",session,code.session)
            device.pressBack()
            peer.acceptAnswer(code)
            assertTrue("Joining phone and inviter connected",peer.connected.await(60,TimeUnit.SECONDS))
            waitText("Watch together",30000)
            assertTrue("Inviter received camera frames from joining phone",peer.frames.await(30,TimeUnit.SECONDS))
            tap("End")
            waitText("New video call")
        }finally{peer.close()}
    }
    private class VirtualPeer(context:Context) {
        val connected=CountDownLatch(1)
        val frames=CountDownLatch(1)
        private val gathering=CountDownLatch(1)
        private val egl=EglBase.create()
        private val factory:PeerConnectionFactory
        private val connection:PeerConnection
        private var video:VideoTrack?=null
        private val sink=VideoSink{frame->if(frame.buffer.width>0&&frame.buffer.height>0)frames.countDown()}
        init {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
            factory=PeerConnectionFactory.builder()
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext,true,true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
            connection=factory.createPeerConnection(PeerConnection.RTCConfiguration(emptyList()).apply{sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN},object:PeerConnection.Observer{
                override fun onSignalingChange(state:PeerConnection.SignalingState){}
                override fun onIceConnectionChange(state:PeerConnection.IceConnectionState){if(state==PeerConnection.IceConnectionState.CONNECTED||state==PeerConnection.IceConnectionState.COMPLETED)connected.countDown()}
                override fun onIceConnectionReceivingChange(receiving:Boolean){}
                override fun onIceGatheringChange(state:PeerConnection.IceGatheringState){if(state==PeerConnection.IceGatheringState.COMPLETE)gathering.countDown()}
                override fun onIceCandidate(candidate:IceCandidate){}
                override fun onIceCandidatesRemoved(candidates:Array<IceCandidate>){}
                override fun onAddStream(stream:MediaStream){}
                override fun onRemoveStream(stream:MediaStream){}
                override fun onDataChannel(channel:DataChannel){}
                override fun onRenegotiationNeeded(){}
                override fun onAddTrack(receiver:RtpReceiver,streams:Array<MediaStream>){
                    val track=receiver.track() as? VideoTrack?:return
                    video=track;track.addSink(sink)
                }
            })?:error("Virtual peer could not initialize")
        }
        private fun step(action:(SdpObserver)->Unit):SessionDescription?{
            val latch=CountDownLatch(1);val result=AtomicReference<SessionDescription?>();val failure=AtomicReference<String?>()
            action(object:SdpObserver{
                override fun onCreateSuccess(sdp:SessionDescription){result.set(sdp);latch.countDown()}
                override fun onSetSuccess(){latch.countDown()}
                override fun onCreateFailure(error:String){failure.set(error);latch.countDown()}
                override fun onSetFailure(error:String){failure.set(error);latch.countDown()}
            })
            assertTrue("SDP callback timed out",latch.await(20,TimeUnit.SECONDS))
            assertNull("SDP operation failed",failure.get())
            return result.get()
        }
        fun offer():String{
            val direction=RtpTransceiver.RtpTransceiverDirection.RECV_ONLY
            connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,RtpTransceiver.RtpTransceiverInit(direction))
            connection.addTransceiver(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,RtpTransceiver.RtpTransceiverInit(direction))
            val sdp=step{connection.createOffer(it,MediaConstraints())}?:error("No offer SDP")
            step{connection.setLocalDescription(it,sdp)}
            assertTrue("Inviter ICE completed",gathering.await(30,TimeUnit.SECONDS))
            return connection.localDescription.description
        }
        fun acceptAnswer(answer:Pairing.Code){
            step{connection.setRemoteDescription(it,SessionDescription(SessionDescription.Type.ANSWER,answer.sdp))}
        }
        fun answer(offer:Pairing.Code):String{
            step{connection.setRemoteDescription(it,SessionDescription(SessionDescription.Type.OFFER,offer.sdp))}
            val sdp=step{connection.createAnswer(it,MediaConstraints())}?:error("No reply SDP")
            step{connection.setLocalDescription(it,sdp)}
            assertTrue("Second peer ICE completed",gathering.await(30,TimeUnit.SECONDS))
            return connection.localDescription.description
        }
        fun close(){
            runCatching{video?.removeSink(sink)}
            runCatching{connection.close()}
            runCatching{connection.dispose()}
            runCatching{factory.dispose()}
            runCatching{egl.release()}
        }
    }
}
