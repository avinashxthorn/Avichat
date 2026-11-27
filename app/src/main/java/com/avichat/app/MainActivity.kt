package com.avichat.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.util.DisplayMetrics
import livekit.org.webrtc.*
import livekit.org.webrtc.audio.JavaAudioDeviceModule
import java.util.UUID

class MainActivity : ComponentActivity() {
    private val bg=Color.parseColor("#11121B")
    private val panel=Color.parseColor("#252638")
    private val ink=Color.parseColor("#F7F4FF")
    private val muted=Color.parseColor("#B8B6CA")
    private val accent=Color.parseColor("#C2ADFF")
    private val red=Color.parseColor("#F4798E")
    private val handler=Handler(Looper.getMainLooper())
    private var factory:PeerConnectionFactory?=null
    private var egl:EglBase?=null
    private var pc:PeerConnection?=null
    private var adm:JavaAudioDeviceModule?=null
    private var cameraCapturer:CameraVideoCapturer?=null
    private var cameraHelper:SurfaceTextureHelper?=null
    private var cameraSource:VideoSource?=null
    private var cameraTrack:VideoTrack?=null
    private var audioSource:AudioSource?=null
    private var audioTrack:AudioTrack?=null
    private var remoteTrack:VideoTrack?=null
    private var videoSender:RtpSender?=null
    private var screenCapturer:ScreenCapturerAndroid?=null
    private var screenHelper:SurfaceTextureHelper?=null
    private var screenSource:VideoSource?=null
    private var screenTrack:VideoTrack?=null
    @Volatile private var screenAudio:PlaybackMixer?=null
    private var cameraRunning=false
    private var starting=false
    private var capturePending=false
    private var shareGeneration=0
    private var iceAttempt=0
    private var everConnected=false
    private var localOnlyMode=false
    private val audioLock=Any()
    private var role=""
    private var session=""
    private var generation=0
    private var connected=false
    private var mic=true
    private var camera=true
    private var front=true
    private var sharing=false
    private var full=false
    private var pendingType=""
    private var localCode=""
    private var localReady=false
    private var previousMode=AudioManager.MODE_NORMAL
    private var previousSpeaker=false
    private var audioModeChanged=false
    private lateinit var status:TextView
    private lateinit var input:EditText
    private lateinit var output:EditText
    private lateinit var outputBox:LinearLayout
    private lateinit var applyAnswer:Button
    private lateinit var codeBox:LinearLayout
    private lateinit var remoteView:SurfaceViewRenderer
    private lateinit var selfView:SurfaceViewRenderer
    private lateinit var selfFrame:FrameLayout
    private lateinit var empty:TextView
    private lateinit var top:LinearLayout
    private lateinit var controls:LinearLayout
    private lateinit var micButton:Button
    private lateinit var cameraButton:Button
    private lateinit var shareButton:Button
    private lateinit var lan:CheckBox
    private var viewReady=false
    private var permissionAction:(()->Unit)?=null
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val work=permissionAction; permissionAction=null
        if(allowed()) work?.invoke() else if(::status.isInitialized) status.text="Camera and microphone permissions are needed."
    }
    private val projection=registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data=result.data
        if(result.resultCode==RESULT_OK && data!=null && connected) {
            val id=generation
            startServiceForCall(true) { capturePending=false; if(id==generation && connected) startSharing(data) else { CallService.current?.updateMode(false); if(viewReady)shareButton.isEnabled=connected||sharing } }
        } else { capturePending=false; if(viewReady)shareButton.isEnabled=connected||sharing; toast("Screen sharing cancelled.") }
    }
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(applicationContext).createInitializationOptions())
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){
                if(pc==null) finish()
                else if(full) toggleFull()
                else android.app.AlertDialog.Builder(this@MainActivity).setTitle("End private call?").setNegativeButton("Stay",null).setPositiveButton("End"){_,_->leave()}.show()
            }
        })
        home()
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
    private fun shape(color:Int,radius:Int=18)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun label(s:String,size:Int,color:Int=ink,bold:Boolean=false)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(color);if(bold)typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    }
    private fun col()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun gap(l:LinearLayout,n:Int){l.addView(View(this),LinearLayout.LayoutParams(1,dp(n)))}
    private fun button(s:String,color:Int=panel,fg:Int=ink,action:()->Unit)=Button(this).apply{
        text=s;isAllCaps=false;textSize=14f;setTextColor(fg);background=shape(color);backgroundTintList=null
        minHeight=0;minimumHeight=0;setPadding(dp(8),dp(6),dp(8),dp(6));setOnClickListener{action()}
    }
    private fun field(hintText:String)=EditText(this).apply{
        hint=hintText;setTextColor(ink);setHintTextColor(muted);textSize=14f;minLines=2;maxLines=4
        background=shape(panel);setPadding(dp(12),dp(10),dp(12),dp(10));gravity=Gravity.TOP
        inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    private fun wide(l:LinearLayout,b:View,h:Int=50){l.addView(b,LinearLayout.LayoutParams(-1,dp(h)))}
    private fun home(message:String=""){
        val scroll=ScrollView(this).apply{setBackgroundColor(bg);isFillViewport=true}
        val body=col().apply{setPadding(dp(24),dp(24),dp(24),dp(24));gravity=Gravity.CENTER_VERTICAL}
        val brand=row()
        brand.addView(ImageView(this).apply{setImageResource(R.drawable.ic_avichat)},LinearLayout.LayoutParams(dp(48),dp(48)))
        brand.addView(label("  AviChat",25,ink,true));body.addView(brand);gap(body,25)
        body.addView(label("DIRECT • PRIVATE • NO ACCOUNT",12,accent,true));gap(body,10)
        body.addView(label("Together,\nwherever you are.",34,ink,true));gap(body,10)
        body.addView(label("Video calls and movie nights, phone to phone. No chat server, account or subscription.",16,muted));gap(body,22)
        lan=CheckBox(this).apply{text="Same Wi-Fi only (no public STUN)";setTextColor(ink);buttonTintList=android.content.res.ColorStateList.valueOf(accent)}
        body.addView(lan);gap(body,6)
        wide(body,button("Create a private call",accent,bg){val localOnly=lan.isChecked;withPermissions{begin("offer",null,localOnly)}},56)
        gap(body,18);body.addView(label("JOIN YOUR PARTNER",12,accent,true));gap(body,8)
        input=field("Paste the invitation code here");body.addView(input);gap(body,8)
        wide(body,button("Join with invitation"){try{
            val code=Pairing.decode(input.text.toString(),"offer")
            val localOnly=lan.isChecked
            withPermissions{begin("answer",code,localOnly)}
        }catch(e:Exception){status.text=e.message?:"Invalid invitation"}},52)
        gap(body,12);status=label(message.ifBlank{"Use a trusted private channel to exchange the two pairing codes."},14,muted);body.addView(status)
        gap(body,12);body.addView(label("Internet mode uses a public STUN address for discovery. Some mobile networks need a TURN relay and cannot connect in this version.",12,muted))
        scroll.addView(body);setContentView(scroll)
    }
    private fun allowed()=listOf(Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO).all{checkSelfPermission(it)==PackageManager.PERMISSION_GRANTED}
    private fun withPermissions(work:()->Unit){
        if(allowed())work() else{permissionAction=work;permissions.launch(arrayOf(Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO))}
    }
    private fun startServiceForCall(project:Boolean,work:()->Unit){
        CallService.onReady=work
        CallService.onError={error->toast(error);if(!project)leave("Unable to start call: "+error) else {capturePending=false;if(viewReady)shareButton.isEnabled=connected}}
        try{startForegroundService(Intent(this,CallService::class.java).putExtra("projection",project))}
        catch(e:Exception){CallService.onReady=null;CallService.onError=null;toast(e.message?:"Service unavailable");if(!project)leave("Unable to start call") else {capturePending=false;if(viewReady)shareButton.isEnabled=connected}}
    }
    private fun begin(kind:String,offer:Pairing.Code?,localOnly:Boolean){
        if(pc!=null||starting)return
        starting=true;localOnlyMode=localOnly;everConnected=false;iceAttempt=0
        generation++;val id=generation
        role=kind;session=offer?.session?:UUID.randomUUID().toString();localCode="";localReady=false;pendingType=""
        connected=false;camera=true;mic=true;front=true;sharing=false
        status.text="Starting private connection…"
        startServiceForCall(false){
            if(id!=generation||isDestroyed)return@startServiceForCall
            try{
                initialize(localOnly,id)
                starting=false
                showCall()
                if(offer==null)createDescription("offer")
                else setRemote(offer){createDescription("answer")}
            }catch(e:Exception){leave("Could not start: "+(e.message?:"Unknown error"))}
        }
    }
    @SuppressLint("MissingPermission")
    private fun initialize(localOnly:Boolean,id:Int){
        check(allowed())
        egl=EglBase.create()
        val manager=getSystemService(AudioManager::class.java)
        previousMode=manager.mode;previousSpeaker=manager.isSpeakerphoneOn
        manager.mode=AudioManager.MODE_IN_COMMUNICATION;manager.isSpeakerphoneOn=true;audioModeChanged=true
        adm=JavaAudioDeviceModule.builder(applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .setAudioBufferCallback { buffer,format,channels,rate,bytes,time ->
                synchronized(audioLock){screenAudio?.mix(buffer,format,channels,rate,bytes) ?: Unit}; time
            }.createAudioDeviceModule()
        val f=PeerConnectionFactory.builder().setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl!!.eglBaseContext,true,true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl!!.eglBaseContext)).createPeerConnectionFactory()
        factory=f
        val ice=if(localOnly)emptyList() else listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        val config=PeerConnection.RTCConfiguration(ice).apply{sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN}
        val p=f.createPeerConnection(config,object:PeerConnection.Observer{
            override fun onSignalingChange(state:PeerConnection.SignalingState){}
            override fun onIceConnectionChange(state:PeerConnection.IceConnectionState){onMain(id){iceState(state)}}
            override fun onIceConnectionReceivingChange(receiving:Boolean){}
            override fun onIceGatheringChange(state:PeerConnection.IceGatheringState){if(state==PeerConnection.IceGatheringState.COMPLETE)onMain(id){publishCode()}}
            override fun onIceCandidate(candidate:IceCandidate){}
            override fun onIceCandidatesRemoved(candidates:Array<IceCandidate>){}
            override fun onAddStream(stream:MediaStream){}
            override fun onRemoveStream(stream:MediaStream){}
            override fun onDataChannel(channel:DataChannel){}
            override fun onRenegotiationNeeded(){}
            override fun onAddTrack(receiver:RtpReceiver,streams:Array<MediaStream>){
                val track=receiver.track() as? VideoTrack ?:return
                onMain(id){
                    if(viewReady && remoteTrack!==track){remoteTrack?.removeSink(remoteView);remoteTrack=track;track.addSink(remoteView);empty.visibility=View.GONE}
                }
            }
        })?:error("Could not initialize peer connection")
        pc=p
        audioSource=f.createAudioSource(MediaConstraints())
        audioTrack=f.createAudioTrack("voice",audioSource)
        p.addTrack(audioTrack,listOf("avichat"))
        val enumerator:CameraEnumerator=if(Camera2Enumerator.isSupported(this)) Camera2Enumerator(this) else Camera1Enumerator(true)
        val name=enumerator.deviceNames.firstOrNull{enumerator.isFrontFacing(it)}?:enumerator.deviceNames.firstOrNull()?:error("No camera available")
        front=enumerator.isFrontFacing(name)
        cameraCapturer=enumerator.createCapturer(name,null)?:error("Camera unavailable")
        cameraHelper=SurfaceTextureHelper.create("AviCamera",egl!!.eglBaseContext)
        cameraSource=f.createVideoSource(false)
        cameraCapturer!!.initialize(cameraHelper,this,cameraSource!!.capturerObserver)
        cameraTrack=f.createVideoTrack("camera",cameraSource)
        cameraCapturer!!.startCapture(1280,720,30);cameraRunning=true
        videoSender=p.addTrack(cameraTrack,listOf("avichat"))?:error("Unable to create video sender")
        tune(1800000)
    }
    private fun onMain(id:Int,work:()->Unit){handler.post{if(id==generation&&!isDestroyed)work()}}
    private fun createDescription(type:String){
        val p=pc?:return
        val id=generation
        pendingType=type;localReady=false
        status.text="Gathering network addresses…"
        val observer=object:SdpObserver{
            override fun onCreateSuccess(sdp:SessionDescription){onMain(id){
                p.setLocalDescription(object:SdpObserver{
                    override fun onSetSuccess(){onMain(id){
                        localReady=true
                        if(p.iceGatheringState()==PeerConnection.IceGatheringState.COMPLETE)publishCode()
                        else handler.postDelayed({if(id==generation&&localReady&&localCode.isEmpty()) { if(p.iceGatheringState()==PeerConnection.IceGatheringState.COMPLETE)publishCode() else { status.text="Network discovery timed out. End and retry on another network." } }},35000)
                    }}
                    override fun onSetFailure(error:String){onMain(id){fail("Cannot create code: "+error)}}
                    override fun onCreateSuccess(sdp:SessionDescription){}
                    override fun onCreateFailure(error:String){}
                },sdp)
            }}
            override fun onCreateFailure(error:String){onMain(id){fail(error)}}
            override fun onSetSuccess(){}
            override fun onSetFailure(error:String){}
        }
        if(type=="offer")p.createOffer(observer,MediaConstraints()) else p.createAnswer(observer,MediaConstraints())
    }
    private fun setRemote(code:Pairing.Code,done:()->Unit){
        val id=generation
        val type=if(code.type=="offer")SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER
        pc?.setRemoteDescription(object:SdpObserver{
            override fun onSetSuccess(){onMain(id){done()}}
            override fun onSetFailure(error:String){onMain(id){fail("Could not accept code: "+error)}}
            override fun onCreateSuccess(sdp:SessionDescription){}
            override fun onCreateFailure(error:String){}
        },SessionDescription(type,code.sdp))
    }
    private fun publishCode(){
        if(!localReady||pendingType.isBlank()||localCode.isNotEmpty())return
        val sdp=pc?.localDescription?.description?:return
        if(!sdp.contains("a=candidate:")){status.text="No network addresses found. End and retry on Wi-Fi.";return}
        if(!localOnlyMode&&!sdp.contains(" typ srflx ")&&!sdp.contains(" typ relay ")) toast("No public IPv4 mapping found; direct internet connection may fail.")
        localCode=Pairing.encode(pendingType,session,sdp)
        if(role=="answer")startConnectionDeadline()
        output.setText(localCode);outputBox.visibility=View.VISIBLE
        status.text=if(role=="offer")"Send invitation, then paste her response below." else "Send this response back to your partner."
        if(role=="offer")applyAnswer.isEnabled=true
    }
    private fun fail(error:String){status.text=error.take(180);toast("End the call and retry if pairing fails.")}
    private fun startConnectionDeadline(){
        val id=generation; val attempt=++iceAttempt
        handler.postDelayed({if(id==generation&&attempt==iceAttempt&&!connected&&viewReady)status.text="No direct connection after 60 seconds. Check that both codes were exchanged; try Wi-Fi or pair again."},60000)
    }
    private fun iceState(state:PeerConnection.IceConnectionState){
        connected=state==PeerConnection.IceConnectionState.CONNECTED||state==PeerConnection.IceConnectionState.COMPLETED
        when(state){
            PeerConnection.IceConnectionState.CONNECTED,PeerConnection.IceConnectionState.COMPLETED->{everConnected=true;iceAttempt++;status.text="Direct encrypted connection";codeBox.visibility=View.GONE}
            PeerConnection.IceConnectionState.CHECKING->status.text="Connecting directly…"
            PeerConnection.IceConnectionState.DISCONNECTED->{status.text="Connection interrupted • waiting for recovery";if(everConnected)startConnectionDeadline()}
            PeerConnection.IceConnectionState.FAILED->{if(sharing)stopSharing();status.text="Direct connection blocked. Try another network or end and pair again."}
            else->{}
        }
        shareButton.isEnabled=(connected||sharing)&&!capturePending
    }
    private fun showCall(){
        val root=col().apply{setBackgroundColor(bg)}
        top=row().apply{setPadding(dp(14),dp(8),dp(8),dp(8))}
        val title=col();title.addView(label("AviChat",21,ink,true));status=label("Preparing private room…",12,accent);title.addView(status)
        top.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        top.addView(button("Full screen"){if(connected)toggleFull() else toast("Connect to your partner first.")},LinearLayout.LayoutParams(-2,dp(42)));root.addView(top)
        codeBox=col().apply{setPadding(dp(12),dp(6),dp(12),dp(6))}
        outputBox=col().apply{visibility=View.GONE}
        output=field("Your pairing code").apply{keyListener=null;setTextIsSelectable(true);maxLines=2}
        outputBox.addView(output)
        val actions=row()
        actions.addView(button("Copy code",accent,bg){if(localCode.isNotBlank()){getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AviChat",localCode).apply{if(Build.VERSION.SDK_INT>=33)description.extras=PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}});toast("Code copied")}},LinearLayout.LayoutParams(0,dp(42),1f))
        actions.addView(button("Share code"){if(localCode.isNotBlank())startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,localCode),"Send private pairing code"))},LinearLayout.LayoutParams(0,dp(42),1f))
        outputBox.addView(actions);codeBox.addView(outputBox)
        input=field("Paste response code")
        applyAnswer=button("Connect with response",accent,bg){try{
            val answer=Pairing.decode(input.text.toString(),"answer")
            require(answer.session==session){"This response belongs to a different call"}
            applyAnswer.isEnabled=false
            setRemote(answer){status.text="Connecting directly…";codeBox.visibility=View.GONE;startConnectionDeadline()}
        }catch(e:Exception){status.text=e.message?:"Invalid response"}}
        applyAnswer.isEnabled=false
        if(role=="offer"){gap(codeBox,5);codeBox.addView(input);wide(codeBox,applyAnswer,44)}
        root.addView(codeBox)
        val stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        remoteView=SurfaceViewRenderer(this);selfView=SurfaceViewRenderer(this)
        remoteView.setSecure(true);selfView.setSecure(true)
        remoteView.init(egl!!.eglBaseContext,null);remoteView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        selfView.init(egl!!.eglBaseContext,null);selfView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);selfView.setMirror(front);selfView.setZOrderMediaOverlay(true)
        stage.addView(remoteView,FrameLayout.LayoutParams(-1,-1))
        empty=label("Waiting for your partner",17,muted).apply{gravity=Gravity.CENTER}
        stage.addView(empty,FrameLayout.LayoutParams(-1,-1))
        selfFrame=FrameLayout(this).apply{background=shape(panel);addView(selfView,FrameLayout.LayoutParams(-1,-1))}
        stage.addView(selfFrame,FrameLayout.LayoutParams(dp(108),dp(142),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(10),dp(10),0)})
        stage.setOnClickListener{if(full)toggleFull()}
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        controls=col().apply{setPadding(dp(9),dp(6),dp(9),dp(10))}
        val buttons=row()
        micButton=button("Mute"){mic=!mic;audioTrack?.setEnabled(mic);micButton.text=if(mic)"Mute" else "Unmute"}
        cameraButton=button("Camera off"){
            if(sharing){toast("Stop screen sharing before changing camera.");return@button}
            setCamera(!camera)
        }
        val flip=button("Flip"){if(!cameraRunning||sharing){toast("Turn on the camera first.");return@button};cameraCapturer?.switchCamera(object:CameraVideoCapturer.CameraSwitchHandler{
            override fun onCameraSwitchDone(isFrontCamera:Boolean){handler.post{if(viewReady){front=isFrontCamera;selfView.setMirror(front)}}}
            override fun onCameraSwitchError(error:String){handler.post{toast(error)}}
        })}
        for(b in listOf(micButton,cameraButton,flip,button("End",red,bg){leave()}))buttons.addView(b,LinearLayout.LayoutParams(0,dp(48),1f).apply{setMargins(dp(2),0,dp(2),0)})
        controls.addView(buttons);gap(controls,6)
        shareButton=button("Share screen + sound",accent,bg){
            if(sharing)stopSharing()
            else if(connected&&!capturePending){
                val launch={capturePending=true;shareButton.isEnabled=false;try{projection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())}catch(e:Exception){capturePending=false;shareButton.isEnabled=connected;toast("Cannot open screen capture")}}
                if(mic)launch() else android.app.AlertDialog.Builder(this).setTitle("Enable audio?").setMessage("Movie audio is mixed with your microphone. Continuing turns your microphone on.").setNegativeButton("Cancel",null).setPositiveButton("Continue"){_,_->mic=true;audioTrack?.setEnabled(true);micButton.text="Mute";launch()}.show()
            }
        };shareButton.isEnabled=false
        wide(controls,shareButton,48);root.addView(controls);setContentView(root)
        viewReady=true;cameraTrack?.addSink(selfView)
    }
    private fun setCamera(enabled:Boolean){
        if(!enabled){cameraTrack?.setEnabled(false);camera=false;pauseCamera()}
        else {try{resumeCamera();cameraTrack?.setEnabled(true);camera=true}catch(e:Exception){camera=false;cameraTrack?.setEnabled(false);toast("Camera unavailable")}}
        if(viewReady){selfFrame.visibility=if(camera&&cameraRunning&&!full&&!sharing)View.VISIBLE else View.GONE;cameraButton.text=if(camera)"Camera off" else "Camera on"}
    }
    private fun pauseCamera(){if(cameraRunning){try{cameraCapturer?.stopCapture();cameraRunning=false}catch(e:Exception){toast("Camera could not stop; end call to release it")}}}
    private fun resumeCamera(){if(!cameraRunning){val c=cameraCapturer?:error("Camera unavailable");c.startCapture(1280,720,30);cameraRunning=true}}
    @Suppress("DEPRECATION")
    private fun screenSize():Pair<Int,Int>{val dm=DisplayMetrics();windowManager.defaultDisplay.getRealMetrics(dm);val scale=minOf(1f,1920f/maxOf(dm.widthPixels,dm.heightPixels),1080f/minOf(dm.widthPixels,dm.heightPixels));return maxOf(2,(dm.widthPixels*scale).toInt()/2*2) to maxOf(2,(dm.heightPixels*scale).toInt()/2*2)}
    private fun tune(bitrate:Int){
        runCatching{
            val sender=videoSender?:return
            val params=sender.parameters
            params.encodings.forEach{it.maxBitrateBps=bitrate;it.maxFramerate=30}
            sender.setParameters(params)
        }
    }
    @SuppressLint("MissingPermission")
    private fun startSharing(data:Intent){
        if(!connected||sharing||!allowed()){if(viewReady)shareButton.isEnabled=connected||sharing;CallService.current?.updateMode(false);return}
        val id=generation;val shareId=++shareGeneration
        try{
            val f=factory?:return
            val c=ScreenCapturerAndroid(data,object:MediaProjection.Callback(){
                override fun onStop(){onMain(id){if(sharing&&shareId==shareGeneration)stopSharing()}}
            })
            screenCapturer=c
            screenHelper=SurfaceTextureHelper.create("AviScreen",egl!!.eglBaseContext)
            screenSource=f.createVideoSource(true)
            c.initialize(screenHelper,this,screenSource!!.capturerObserver)
            val (w,h)=screenSize()
            c.startCapture(w,h,30)
            screenTrack=f.createVideoTrack("screen",screenSource)
            check(videoSender?.setTrack(screenTrack,false)==true){"Could not switch to screen"}
            sharing=true;pauseCamera();selfFrame.visibility=View.GONE;tune(4500000)
            try{val projection=requireNotNull(c.mediaProjection){"Screen permission was revoked"};synchronized(audioLock){screenAudio=PlaybackMixer(projection){message->onMain(id){if(sharing&&shareGeneration==shareId)toast(message)}}}}
            catch(e:Exception){toast("Screen sharing started without playback audio")}
            shareButton.isEnabled=true;shareButton.text="Stop sharing";status.text="Sharing screen • voice stays connected"
            toast("Only permitted apps can share sound. Use headphones.")
        }catch(e:Exception){stopSharing();toast(e.message?:"Screen capture failed")}
    }
    private fun stopSharing(restartService:Boolean=true){
        val wasSharing=sharing||screenCapturer!=null
        sharing=false;capturePending=false;shareGeneration++
        synchronized(audioLock){runCatching{screenAudio?.close()};screenAudio=null}
        runCatching{videoSender?.setTrack(cameraTrack,false)}
        runCatching{screenCapturer?.stopCapture()};runCatching{screenCapturer?.dispose()};screenCapturer=null
        runCatching{screenTrack?.dispose()};screenTrack=null
        runCatching{screenSource?.dispose()};screenSource=null
        runCatching{screenHelper?.dispose()};screenHelper=null
        if(wasSharing&&restartService&&camera){try{resumeCamera()}catch(e:Exception){camera=false;cameraTrack?.setEnabled(false);toast("Could not restore camera")}}
        if(viewReady&&wasSharing){selfFrame.visibility=if(camera&&cameraRunning&&!full)View.VISIBLE else View.GONE;cameraButton.text=if(camera)"Camera off" else "Camera on"}
        tune(1800000)
        if(viewReady){shareButton.text="Share screen + sound";shareButton.isEnabled=connected;status.text=if(connected)"Direct encrypted connection" else "Connection interrupted"}
        if(restartService&&pc!=null)CallService.current?.updateMode(false)
    }
    private fun toggleFull(){
        if(!viewReady)return
        full=!full;top.visibility=if(full)View.GONE else View.VISIBLE;controls.visibility=if(full)View.GONE else View.VISIBLE
        selfFrame.visibility=if(!full&&camera&&cameraRunning&&!sharing)View.VISIBLE else View.GONE
        window.decorView.systemUiVisibility=if(full)5894 else 0
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun leave(message:String="",showHome:Boolean=true){
        generation++;starting=false;connected=false;permissionAction=null;CallService.onReady=null;CallService.onError=null
        stopSharing(false)
        if(viewReady){
            runCatching{remoteTrack?.removeSink(remoteView);cameraTrack?.removeSink(selfView)}
            runCatching{remoteView.release()};runCatching{selfView.release()}
        }
        viewReady=false;remoteTrack=null
        if(cameraRunning)runCatching{cameraCapturer?.stopCapture()};runCatching{cameraCapturer?.dispose()};cameraCapturer=null;cameraRunning=false
        runCatching{pc?.close()};runCatching{pc?.dispose()};pc=null;videoSender=null
        runCatching{cameraTrack?.dispose()};cameraTrack=null
        runCatching{audioTrack?.dispose()};audioTrack=null
        runCatching{cameraSource?.dispose()};cameraSource=null
        runCatching{audioSource?.dispose()};audioSource=null
        runCatching{cameraHelper?.dispose()};cameraHelper=null
        runCatching{factory?.dispose()};factory=null
        runCatching{adm?.release()};adm=null
        runCatching{egl?.release()};egl=null
        if(audioModeChanged){val m=getSystemService(AudioManager::class.java);m.mode=previousMode;m.isSpeakerphoneOn=previousSpeaker;audioModeChanged=false}
        stopService(Intent(this,CallService::class.java));full=false;window.decorView.systemUiVisibility=0
        if(showHome&&!isFinishing&&!isDestroyed)home(message)
    }
    override fun onDestroy(){leave(showHome=false);handler.removeCallbacksAndMessages(null);super.onDestroy()}
}
