package com.avichat.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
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
    private val bg=Color.parseColor("#F6F5F2")
    private val panel=Color.parseColor("#E9E8E5")
    private val ink=Color.parseColor("#172B2A")
    private val muted=Color.parseColor("#586966")
    private val accent=Color.parseColor("#006A60")
    private val red=Color.parseColor("#D5494D")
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
    private lateinit var stageView:FrameLayout
    private lateinit var pairingPanel:LinearLayout
    private lateinit var pairingTitle:TextView
    private lateinit var pairingHint:TextView
    private lateinit var responseButton:Button
    private lateinit var fullButton:Button
    private lateinit var waitingProgress:ProgressBar
    private var relayUrls=listOf<String>()
    private var relayUser=""
    private var relayPassword=""
    private var localOnlySetting=false
    private var responseApplied=false
    private var pairingFailure=false
    private var shareCodeReceived=false
    private var viewReady=false
    private var incomingDialog:android.app.AlertDialog?=null
    private val white=Color.WHITE
    private val mint=Color.parseColor("#D7F0E4")
    private val line=Color.parseColor("#DBE1DB")
    private var callStarted=0L
    private var clockGeneration=0
    private val callBg=Color.parseColor("#101C1C")
    private val callPanel=Color.parseColor("#2B3938")
    private var permissionAction:(()->Unit)?=null
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val work=permissionAction; permissionAction=null
        if(allowed()) work?.invoke() else if(::status.isInitialized){status.visibility=View.VISIBLE;status.text="Allow camera and microphone to make a call."}
    }
    private val invitePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
        if(uri!=null)handleIncoming(Intent(Intent.ACTION_VIEW,uri))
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
        File(cacheDir,"invitations").listFiles()?.forEach{it.delete()}
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(applicationContext).createInitializationOptions())
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){
                if(pc==null&&!starting) finish()
                else if(full) toggleFull()
                else android.app.AlertDialog.Builder(this@MainActivity).setTitle("End private call?").setNegativeButton("Stay",null).setPositiveButton("End"){_,_->leave()}.show()
            }
        })
        home()
        handleIncoming(intent)
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);handleIncoming(intent)}
    private fun dp(n:Int)=(n*resources.displayMetrics.density+0.5f).toInt()
    private fun shape(color:Int,radius:Int=18)=GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
    private fun outlined(color:Int,radius:Int=20)=shape(color,radius).apply{setStroke(dp(1),line)}
    private fun gradient(start:Int,end:Int,radius:Int=28)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(start,end)).apply{cornerRadius=dp(radius).toFloat()}
    private fun ripple(drawable:android.graphics.drawable.Drawable)=RippleDrawable(ColorStateList.valueOf(0x22006A60),drawable,null)
    private fun label(s:String,size:Int,color:Int=ink,bold:Boolean=false)=TextView(this).apply{
        text=s;textSize=size.toFloat();setTextColor(color);if(bold)typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    }
    private fun col()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun gap(l:LinearLayout,n:Int){l.addView(View(this),LinearLayout.LayoutParams(1,dp(n)))}
    private fun button(s:String,color:Int=panel,fg:Int=ink,action:()->Unit)=Button(this).apply{
        text=s;isAllCaps=false;textSize=16f;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);setTextColor(fg)
        background=RippleDrawable(ColorStateList.valueOf(0x223D79C0),shape(color,18),null);backgroundTintList=null
        minHeight=0;minimumHeight=0;setPadding(dp(12),dp(8),dp(12),dp(8));setOnClickListener{action()}
    }
    private fun field(hintText:String)=EditText(this).apply{
        hint=hintText;setTextColor(ink);setHintTextColor(muted);textSize=14f;minLines=2;maxLines=4
        background=shape(panel);setPadding(dp(12),dp(10),dp(12),dp(10));gravity=Gravity.TOP
        inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private fun wide(l:LinearLayout,b:View,h:Int=50){l.addView(b,LinearLayout.LayoutParams(-1,dp(h)))}
    private fun centerText(s:String,size:Int,color:Int=ink,bold:Boolean=false)=label(s,size,color,bold).apply{gravity=Gravity.CENTER}
    private fun clipboardText():String {
        val clip=getSystemService(ClipboardManager::class.java).primaryClip
        return if(clip!=null&&clip.itemCount>0)clip.getItemAt(0).coerceToText(this).toString().trim() else ""
    }
    private fun extractCode(raw:String):String {
        val clean=raw.trim()
        val match=Regex("AV3\\.[A-Za-z0-9_-]+").find(clean)
        return match?.value ?: clean
    }
    private fun pasteDialog(isAnswer:Boolean,accept:(Pairing.Code)->Unit){
        val layout=col().apply{setPadding(dp(22),dp(10),dp(22),dp(6))}
        val entry=field(if(isAnswer)"Paste their reply" else "Paste their invitation")
        val clip=extractCode(clipboardText())
        if(clip.startsWith("AV3."))entry.setText(clip)
        layout.addView(entry)
        gap(layout,10)
        wide(layout,button("Paste from clipboard"){entry.setText(extractCode(clipboardText()))},44)
        val hint=label("",13,red);layout.addView(hint)
        val dialog=android.app.AlertDialog.Builder(this)
            .setTitle(if(isAnswer)"Connect to your partner" else "Join a call")
            .setView(layout).setNegativeButton("Cancel",null).setPositiveButton(if(isAnswer)"Connect" else "Join",null).create()
        dialog.setOnShowListener{dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            try{
                val code=Pairing.decode(extractCode(entry.text.toString()),if(isAnswer)"answer" else "offer")
                if(isAnswer)require(code.session==session){"This reply belongs to a different call"}
                dialog.dismiss();accept(code)
            }catch(e:Exception){hint.text="That invitation or reply is not valid. Copy the complete message and try again."}
        }}
        dialog.show()
    }
    private fun networkSettings(){
        val layout=col().apply{setPadding(dp(22),dp(8),dp(22),dp(8))}
        layout.addView(label("Usually nothing needs to be changed here. A private TURN relay can help when mobile networks block direct calls.",14,muted))
        val local=CheckBox(this).apply{text="Local Wi-Fi only";isChecked=localOnlySetting;setTextColor(ink)}
        layout.addView(local)
        val urls=field("Optional relay URL (turn: or turns:)").apply{setText(relayUrls.joinToString(", "))}
        val user=field("Relay username").apply{setText(relayUser);minLines=1;maxLines=1}
        val secret=field("Relay password").apply{setText(relayPassword);minLines=1;maxLines=1;inputType=129}
        layout.addView(urls);gap(layout,8);layout.addView(user);gap(layout,8);layout.addView(secret)
        val hint=label("Credentials stay in memory until the app closes.",12,muted);layout.addView(hint)
        val dialog=android.app.AlertDialog.Builder(this).setTitle("Connection settings").setView(layout).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        dialog.setOnShowListener{dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val values=urls.text.toString().split(",").map{it.trim()}.filter{it.isNotEmpty()}
            if(values.size>4||values.any{!it.startsWith("turn:")&&!it.startsWith("turns:")}||(values.isNotEmpty()&&(user.text.isBlank()||secret.text.isBlank()))){hint.text="Enter valid TURN addresses, username and password.";return@setOnClickListener}
            localOnlySetting=local.isChecked;relayUrls=values;relayUser=user.text.toString().trim();relayPassword=secret.text.toString();dialog.dismiss()
        }}
        dialog.show()
    }
    private fun iconButton(textValue:String,iconRes:Int,color:Int,foreground:Int,action:()->Unit):Button=button(textValue,color,foreground,action).apply{
        val d=getDrawable(iconRes)?.mutate();d?.setTint(foreground);d?.setBounds(0,0,dp(22),dp(22));setCompoundDrawables(d,null,null,null);compoundDrawablePadding=dp(12);gravity=Gravity.CENTER
    }
    private fun smallAction(textValue:String,iconRes:Int,action:()->Unit):Button=button(textValue,callPanel,white,action).apply{
        textSize=12f;val d=getDrawable(iconRes)?.mutate();d?.setTint(white);d?.setBounds(0,0,dp(24),dp(24));setCompoundDrawables(null,d,null,null);compoundDrawablePadding=dp(4);gravity=Gravity.CENTER;setPadding(dp(3),dp(10),dp(3),dp(7))
    }
    private fun actionCard(title:String,subtitle:String,iconRes:Int,primary:Boolean,onTap:()->Unit):LinearLayout {
        val fg=if(primary)white else ink
        return row().apply{
            gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(88);setPadding(dp(16),dp(14),dp(14),dp(14))
            background=ripple(if(primary)gradient(accent,Color.parseColor("#00584F"),22) else outlined(white,22))
            isClickable=true;isFocusable=true;contentDescription=title+". "+subtitle
            val tile=FrameLayout(this@MainActivity).apply{background=shape(if(primary)Color.parseColor("#30867C") else mint,17)}
            tile.addView(ImageView(this@MainActivity).apply{setImageResource(iconRes);setColorFilter(if(primary)white else accent);setPadding(dp(12),dp(12),dp(12),dp(12))},FrameLayout.LayoutParams(-1,-1))
            addView(tile,LinearLayout.LayoutParams(dp(54),dp(54)))
            val words=col().apply{setPadding(dp(14),0,dp(8),0);addView(label(title,19,fg,true));gap(this,4);addView(label(subtitle,13,if(primary)Color.parseColor("#D5F3EA") else muted))}
            addView(words,LinearLayout.LayoutParams(0,-2,1f))
            addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.ic_arrow);setColorFilter(fg)},LinearLayout.LayoutParams(dp(24),dp(24)))
            setOnClickListener{onTap()}
        }
    }
    private fun home(message:String=""){
        window.statusBarColor=bg;window.navigationBarColor=bg
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val scroll=ScrollView(this).apply{setBackgroundColor(bg);isFillViewport=true;isVerticalScrollBarEnabled=false}
        val body=col().apply{setPadding(dp(22),dp(14),dp(22),dp(24))}
        val brand=row()
        val mark=ImageView(this).apply{setImageResource(R.drawable.ic_avichat);background=shape(accent,14);clipToOutline=true}
        brand.addView(mark,LinearLayout.LayoutParams(dp(44),dp(44)))
        val wordmark=col().apply{setPadding(dp(11),0,0,0);addView(label("AviChat",23,ink,true));addView(label("Just the two of you.",11,muted))}
        brand.addView(wordmark,LinearLayout.LayoutParams(0,-2,1f))
        val more=ImageButton(this).apply{setImageResource(R.drawable.ic_settings);setColorFilter(ink);contentDescription="Connection settings";background=ripple(outlined(white,24));setPadding(dp(13),dp(13),dp(13),dp(13));setOnClickListener{networkSettings()}}
        brand.addView(more,LinearLayout.LayoutParams(dp(48),dp(48)));body.addView(brand);gap(body,26)
        body.addView(label("Your little world",30,ink,true));gap(body,5)
        body.addView(label("Closer, even when you're far apart.",15,muted));gap(body,20)
        val hero=FrameLayout(this).apply{background=gradient(Color.parseColor("#174A43"),Color.parseColor("#0B302E"),28);clipToOutline=true}
        hero.addView(TogetherArt(this),FrameLayout.LayoutParams(-1,dp(196)))
        val heroWords=col().apply{
            setPadding(dp(21),dp(16),dp(21),dp(18))
            addView(label("MAKE TIME FOR US",10,Color.parseColor("#A9DDD0"),true));gap(this,6)
            addView(label("A little closer.",25,white,true));gap(this,4)
            addView(label("Talk, laugh, watch together.",13,Color.parseColor("#D1E8E0")))
        }
        hero.addView(heroWords,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        body.addView(hero,LinearLayout.LayoutParams(-1,dp(260)));gap(body,25)
        body.addView(label("Let's connect",19,ink,true));gap(body,12)
        body.addView(actionCard("New video call","Invite your person",R.drawable.ic_video,true){withPermissions{begin("offer",null,localOnlySetting)}},LinearLayout.LayoutParams(-1,-2));gap(body,12)
        body.addView(actionCard("Join a call","Open their invitation",R.drawable.ic_join,false){joinOptions()},LinearLayout.LayoutParams(-1,-2))
        status=label(message,14,red);status.visibility=if(message.isBlank())View.GONE else View.VISIBLE;gap(body,8);body.addView(status)
        gap(body,20)
        val privacy=row().apply{gravity=Gravity.CENTER;addView(ImageView(this@MainActivity).apply{setImageResource(R.drawable.ic_lock);setColorFilter(accent)},LinearLayout.LayoutParams(dp(16),dp(16)));addView(label("  Encrypted calls · No account needed",12,muted))}
        body.addView(privacy,LinearLayout.LayoutParams(-1,dp(28)))
        scroll.addView(body);setContentView(scroll)
    }
    /** Local vector illustration, scales to the available screen width. */
    private class TogetherArt(context:Context):View(context){
        private val p=Paint(Paint.ANTI_ALIAS_FLAG)
        private fun fill(canvas:Canvas,color:Int,l:Float,t:Float,r:Float,b:Float,rad:Float){p.shader=null;p.color=color;p.style=Paint.Style.FILL;canvas.drawRoundRect(RectF(l,t,r,b),rad,rad,p)}
        private fun circle(canvas:Canvas,color:Int,x:Float,y:Float,r:Float){p.shader=null;p.color=color;p.style=Paint.Style.FILL;canvas.drawCircle(x,y,r,p)}
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas);val s=minOf(width/320f,height/196f);canvas.save();canvas.translate((width-320*s)/2,0f);canvas.scale(s,s)
            p.color=0x335CC5AE;p.style=Paint.Style.STROKE;p.strokeWidth=1f
            for(r in listOf(68f,88f,110f))canvas.drawCircle(160f,83f,r,p)
            p.style=Paint.Style.FILL
            canvas.save();canvas.rotate(-9f,101f,84f)
            fill(canvas,0xFFB9DED0.toInt(),37f,22f,151f,143f,17f)
            fill(canvas,0xFFDBEEE5.toInt(),43f,28f,145f,137f,13f)
            circle(canvas,0xFFE1AE86.toInt(),94f,70f,24f)
            fill(canvas,0xFF5C9382.toInt(),60f,95f,128f,136f,21f)
            canvas.restore()
            canvas.save();canvas.rotate(10f,219f,91f)
            fill(canvas,0xFFE5C9A7.toInt(),166f,35f,282f,158f,17f)
            fill(canvas,0xFFF4E7D4.toInt(),172f,41f,276f,152f,13f)
            circle(canvas,0xFFBA8665.toInt(),224f,84f,24f)
            fill(canvas,0xFFB77F61.toInt(),190f,109f,258f,151f,21f)
            canvas.restore()
            circle(canvas,0xFFDAF3E9.toInt(),160f,85f,23f)
            val heart=android.graphics.Path().apply{moveTo(160f,98f);cubicTo(132f,79f,150f,66f,160f,79f);cubicTo(170f,66f,188f,79f,160f,98f);close()}
            p.color=0xFF006A60.toInt();canvas.drawPath(heart,p)
            for((x,y) in listOf(20f to 48f,294f to 62f,156f to 22f,286f to 143f)){circle(canvas,0xFFBCE7D6.toInt(),x,y,3f)}
            canvas.restore()
        }
    }
    private fun joinOptions(){
        android.app.AlertDialog.Builder(this).setTitle("Join a call")
            .setMessage("Choose the invitation your partner sent you.")
            .setPositiveButton("Open invitation"){_,_->invitePicker.launch(arrayOf("*/*"))}
            .setNeutralButton("Paste instead"){_,_->pasteDialog(false){code->withPermissions{begin("answer",code,localOnlySetting)}}}
            .setNegativeButton("Cancel",null).show()
    }
    private fun replyOptions(){
        android.app.AlertDialog.Builder(this).setTitle("Open their reply")
            .setMessage("Choose the reply file your partner sent back.")
            .setPositiveButton("Open reply"){_,_->invitePicker.launch(arrayOf("*/*"))}
            .setNeutralButton("Paste instead"){_,_->pasteDialog(true){answer->acceptReply(answer)}}
            .setNegativeButton("Cancel",null).show()
    }
    private fun shareInvitation(){
        if(localCode.isBlank())return
        try{
            val directory=File(cacheDir,"invitations").apply{mkdirs()}
            val file=File(directory,if(role=="offer")"AviChat-invitation.avichat" else "AviChat-reply.avichat")
            file.writeText(localCode,Charsets.UTF_8)
            val uri=FileProvider.getUriForFile(this,packageName+".invites",file)
            val send=Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData=ClipData.newRawUri("AviChat invitation",uri)
            startActivity(Intent.createChooser(send,if(role=="offer")"Send invitation" else "Send reply"))
        }catch(e:Exception){toast("Couldn't share the file. Use Copy instead.")}
    }
    private fun handleIncoming(intent:Intent?){
        if(intent==null)return
        val action=intent.action
        if(action!=Intent.ACTION_VIEW&&action!=Intent.ACTION_SEND)return
        try{
            val uri=if(action==Intent.ACTION_VIEW)intent.data else if(Build.VERSION.SDK_INT>=33)intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            val text=if(uri!=null){
                require(uri.scheme=="content"){"Unsupported invitation"}
                val bytes=contentResolver.openInputStream(uri)?.use{stream->
                    val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096)
                    while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=150000);out.write(b,0,n)}
                    out.toString("UTF-8")
                }?:error("Cannot read invitation")
                bytes
            }else intent.getStringExtra(Intent.EXTRA_TEXT)?:error("No invitation")
            require(text.length<=150000){"Invitation too large"}
            val code=extractCode(text)
            val type=if(pc!=null&&role=="offer"&&!responseApplied)"answer" else "offer"
            val data=Pairing.decode(code,type)
            if(type=="answer"){
                require(data.session==session){"Reply belongs to another call"}
                incomingDialog?.dismiss()
                incomingDialog=android.app.AlertDialog.Builder(this).setTitle("Ready to connect?").setMessage("Only accept a reply from your partner.").setNegativeButton("Cancel",null)
                    .setPositiveButton("Connect"){_,_->acceptReply(data)}.show()
            }else{
                require(pc==null&&!starting){"End your current call first"}
                incomingDialog?.dismiss()
                incomingDialog=android.app.AlertDialog.Builder(this).setTitle("Join video call?").setMessage("Only open invitations from someone you trust.").setNegativeButton("Cancel",null)
                    .setPositiveButton("Join"){_,_->withPermissions{begin("answer",data,localOnlySetting)}}.show()
            }
        }catch(e:Exception){toast("This isn't a valid invitation or reply for your current call.")}
    }
    private fun acceptReply(answer:Pairing.Code){
        if(responseApplied||role!="offer"||answer.session!=session||pc==null)return
        responseApplied=true;responseButton.isEnabled=false;waitingProgress.visibility=View.VISIBLE
        pairingTitle.text="Connecting…";pairingHint.text="Keep AviChat open on both phones."
        setRemote(answer){status.text="Connecting…";outputBox.visibility=View.GONE;responseButton.visibility=View.GONE;startConnectionDeadline()}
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
        callStarted=0;clockGeneration++
        starting=true;localOnlyMode=localOnly;everConnected=false;iceAttempt=0;responseApplied=false;pairingFailure=false;shareCodeReceived=false
        generation++;val id=generation
        role=kind;session=offer?.session?:UUID.randomUUID().toString();localCode="";localReady=false;pendingType=""
        connected=false;camera=true;mic=true;front=true;sharing=false
        status.visibility=View.VISIBLE;status.text="Starting call…"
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
        val ice=if(localOnly)emptyList() else buildList{
            add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
            add(PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer())
            for(url in relayUrls)add(PeerConnection.IceServer.builder(url).setUsername(relayUser).setPassword(relayPassword).createIceServer())
        }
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
        status.text="Preparing your invitation…"
        val observer=object:SdpObserver{
            override fun onCreateSuccess(sdp:SessionDescription){onMain(id){
                p.setLocalDescription(object:SdpObserver{
                    override fun onSetSuccess(){onMain(id){
                        localReady=true
                        if(p.iceGatheringState()==PeerConnection.IceGatheringState.COMPLETE)publishCode()
                        else handler.postDelayed({if(id==generation&&localReady&&localCode.isEmpty()) { if(p.iceGatheringState()==PeerConnection.IceGatheringState.COMPLETE)publishCode() else { showPairingFailure("Could not prepare a connection. Try another network and start again.") } }},35000)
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
        if(!sdp.contains("a=candidate:")){showPairingFailure("No connection found. Check your internet and try again.");return}
        
        localCode=Pairing.encode(pendingType,session,sdp)
        if(role=="answer")startConnectionDeadline()
        waitingProgress.visibility=View.GONE
        outputBox.visibility=View.VISIBLE
        status.text="Waiting for your partner"
        pairingTitle.text=if(role=="offer")"Invite your partner" else "Almost there"
        pairingHint.text=if(role=="offer")"Send an invitation to your partner. Open their reply here when it arrives." else "Send your reply to your partner. They open it to start the call."
        if(role=="offer")responseButton.visibility=View.VISIBLE
    }
    private fun showPairingFailure(message:String){
        status.text="Could not connect"
        if(viewReady&&!everConnected){pairingFailure=true;waitingProgress.visibility=View.GONE;pairingTitle.text="Could not connect";pairingHint.text=message;pairingPanel.visibility=View.VISIBLE;(pairingPanel.parent as? View)?.visibility=View.VISIBLE;stageView.visibility=View.GONE;controls.visibility=View.GONE}
        else if(viewReady){status.text=message;toast(message)}
    }
    private fun fail(error:String){showPairingFailure("Could not connect. Check the invitation and try a new call.")}
    private fun startConnectionDeadline(){
        val id=generation; val attempt=++iceAttempt
        handler.postDelayed({if(id==generation&&attempt==iceAttempt&&!connected&&viewReady)showPairingFailure("No connection yet. Check the reply was sent. If your networks block direct calls, a relay is needed.")},60000)
    }
    private fun iceState(state:PeerConnection.IceConnectionState){
        connected=state==PeerConnection.IceConnectionState.CONNECTED||state==PeerConnection.IceConnectionState.COMPLETED
        when(state){
            PeerConnection.IceConnectionState.CONNECTED,PeerConnection.IceConnectionState.COMPLETED->{everConnected=true;iceAttempt++;if(callStarted==0L){callStarted=SystemClock.elapsedRealtime();startCallClock()};status.text="Connected";pairingPanel.visibility=View.GONE;(pairingPanel.parent as? View)?.visibility=View.GONE;stageView.visibility=View.VISIBLE;controls.visibility=View.VISIBLE;fullButton.visibility=View.VISIBLE;top.setBackgroundColor(callBg);status.setTextColor(Color.parseColor("#91E5B3"));(top.getChildAt(0) as LinearLayout).getChildAt(0).let{(it as TextView).setTextColor(white)};window.statusBarColor=callBg;window.navigationBarColor=callBg;window.decorView.systemUiVisibility=0}
            PeerConnection.IceConnectionState.CHECKING->status.text="Connecting…"
            PeerConnection.IceConnectionState.DISCONNECTED->{status.text="Reconnecting…";if(everConnected)startConnectionDeadline()}
            PeerConnection.IceConnectionState.FAILED->{if(sharing)stopSharing();showPairingFailure("Your networks may block direct calls. Try another internet connection or configure a relay in Settings.")}
            else->{}
        }
        shareButton.isEnabled=(connected||sharing)&&!capturePending
    }
    private fun startCallClock(){
        val id=++clockGeneration
        fun tick(){if(id!=clockGeneration||!viewReady||callStarted==0L)return
            if(connected&&!sharing){val sec=(SystemClock.elapsedRealtime()-callStarted)/1000;status.text=String.format(java.util.Locale.US,"Connected  ·  %02d:%02d",sec/60,sec%60)}
            handler.postDelayed({tick()},1000)
        };handler.postDelayed({tick()},1000)
    }
    private fun showCall(){
        val root=col().apply{setBackgroundColor(bg)}
        top=row().apply{setPadding(dp(14),dp(8),dp(8),dp(8))}
        val title=col();title.addView(label("AviChat",22,ink,true));status=label("Preparing call…",12,accent);title.addView(status)
        top.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        fullButton=iconButton("Full screen",R.drawable.ic_expand,callPanel,white){if(connected)toggleFull()}.apply{visibility=View.GONE;textSize=12f}
        top.addView(fullButton,LinearLayout.LayoutParams(-2,dp(44)));root.addView(top)
        pairingPanel=col().apply{gravity=Gravity.CENTER;setPadding(dp(24),dp(12),dp(24),dp(18))}
        val icon=ImageView(this).apply{setImageResource(R.drawable.ic_video);setColorFilter(accent);setPadding(dp(21),dp(21),dp(21),dp(21));background=shape(mint,28)}
        pairingPanel.addView(icon,LinearLayout.LayoutParams(dp(82),dp(82)));gap(pairingPanel,20)
        pairingTitle=centerText("Getting your call ready",27,ink,true);pairingPanel.addView(pairingTitle);gap(pairingPanel,10)
        pairingHint=centerText("This may take a few seconds.",15,muted);pairingPanel.addView(pairingHint);gap(pairingPanel,18)
        waitingProgress=ProgressBar(this).apply{indeterminateTintList=ColorStateList.valueOf(accent)};pairingPanel.addView(waitingProgress,LinearLayout.LayoutParams(dp(32),dp(32)))
        outputBox=col().apply{visibility=View.GONE}
        wide(outputBox,iconButton(if(role=="offer")"Send invitation" else "Send reply",R.drawable.ic_send,accent,white){shareInvitation()},60)
        gap(outputBox,8)
        wide(outputBox,button("Copy instead",Color.TRANSPARENT,accent){
            if(localCode.isNotBlank()){getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AviChat",localCode).apply{if(Build.VERSION.SDK_INT>=33)description.extras=PersistableBundle().apply{putBoolean("android.content.extra.IS_SENSITIVE",true)}});toast("Copied")}
        },48)
        pairingPanel.addView(outputBox,LinearLayout.LayoutParams(-1,-2))
        gap(pairingPanel,12)
        responseButton=button("Open reply",white,accent){if(!responseApplied)replyOptions()}.apply{visibility=View.GONE}
        wide(pairingPanel,responseButton,52);gap(pairingPanel,12)
        wide(pairingPanel,button("Cancel",Color.TRANSPARENT,red){leave()},48)
        val pairingScroll=ScrollView(this).apply{isFillViewport=true;addView(pairingPanel)}
        root.addView(pairingScroll,LinearLayout.LayoutParams(-1,0,1f))
        val stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK);visibility=View.GONE};stageView=stage
        remoteView=SurfaceViewRenderer(this);selfView=SurfaceViewRenderer(this)
        remoteView.setSecure(true);selfView.setSecure(true)
        remoteView.init(egl!!.eglBaseContext,null);remoteView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        selfView.init(egl!!.eglBaseContext,null);selfView.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL);selfView.setMirror(front);selfView.setZOrderMediaOverlay(true)
        stage.addView(remoteView,FrameLayout.LayoutParams(-1,-1))
        empty=label("Waiting for video…",17,Color.parseColor("#B9D5CB")).apply{gravity=Gravity.CENTER}
        stage.addView(empty,FrameLayout.LayoutParams(-1,-1))
        selfFrame=FrameLayout(this).apply{background=shape(panel);addView(selfView,FrameLayout.LayoutParams(-1,-1))}
        stage.addView(selfFrame,FrameLayout.LayoutParams(dp(108),dp(142),Gravity.TOP or Gravity.END).apply{setMargins(0,dp(10),dp(10),0)})
        stage.setOnClickListener{if(full)toggleFull()}
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        controls=col().apply{setPadding(dp(18),dp(12),dp(18),dp(16));visibility=View.GONE;setBackgroundColor(callBg)}
        val buttons=row()
        micButton=smallAction("Mute",R.drawable.ic_mic){mic=!mic;audioTrack?.setEnabled(mic);micButton.text=if(mic)"Mute" else "Unmute";micButton.alpha=if(mic)1f else 0.65f}
        cameraButton=smallAction("Camera",R.drawable.ic_video){
            if(sharing){toast("Stop screen sharing before changing camera.");return@smallAction}
            setCamera(!camera)
        }
        val flip=smallAction("Flip",R.drawable.ic_flip){if(!cameraRunning||sharing){toast("Turn on the camera first.");return@smallAction};cameraCapturer?.switchCamera(object:CameraVideoCapturer.CameraSwitchHandler{
            override fun onCameraSwitchDone(isFrontCamera:Boolean){handler.post{if(viewReady){front=isFrontCamera;selfView.setMirror(front)}}}
            override fun onCameraSwitchError(error:String){handler.post{toast(error)}}
        })}
        for(b in listOf(micButton,cameraButton,flip,smallAction("End",R.drawable.ic_end){leave()}.apply{background=shape(red,18)}))buttons.addView(b,LinearLayout.LayoutParams(0,dp(68),1f).apply{setMargins(dp(3),0,dp(3),0)})
        controls.addView(buttons);gap(controls,6)
        shareButton=iconButton("Watch together",R.drawable.ic_screen,mint,Color.parseColor("#123F37")){
            if(sharing)stopSharing()
            else if(connected&&!capturePending){
                val launch={capturePending=true;shareButton.isEnabled=false;try{projection.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())}catch(e:Exception){capturePending=false;shareButton.isEnabled=connected;toast("Cannot open screen capture")}}
                if(mic)launch() else android.app.AlertDialog.Builder(this).setTitle("Enable audio?").setMessage("Movie audio is mixed with your microphone. Continuing turns your microphone on.").setNegativeButton("Cancel",null).setPositiveButton("Continue"){_,_->mic=true;audioTrack?.setEnabled(true);micButton.text="Mute";launch()}.show()
            }
        };shareButton.isEnabled=false
        wide(controls,shareButton,58);root.addView(controls);setContentView(root)
        viewReady=true;cameraTrack?.addSink(selfView)
    }
    private fun setCamera(enabled:Boolean){
        if(!enabled){cameraTrack?.setEnabled(false);camera=false;pauseCamera()}
        else {try{resumeCamera();cameraTrack?.setEnabled(true);camera=true}catch(e:Exception){camera=false;cameraTrack?.setEnabled(false);toast("Camera unavailable")}}
        if(viewReady){selfFrame.visibility=if(camera&&cameraRunning&&!full&&!sharing)View.VISIBLE else View.GONE;cameraButton.text=if(camera)"Camera" else "Camera off"}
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
            shareButton.isEnabled=true;shareButton.text="Stop sharing";status.text="Sharing screen"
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
        if(viewReady&&wasSharing){selfFrame.visibility=if(camera&&cameraRunning&&!full)View.VISIBLE else View.GONE;cameraButton.text=if(camera)"Camera" else "Camera off"}
        tune(1800000)
        if(viewReady){shareButton.text="Watch together";shareButton.isEnabled=connected;status.text=if(connected)"Connected" else "Reconnecting…"}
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
        generation++;clockGeneration++;callStarted=0;starting=false;connected=false;permissionAction=null;CallService.onReady=null;CallService.onError=null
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
        File(cacheDir,"invitations").listFiles()?.forEach{it.delete()}
        incomingDialog?.dismiss();incomingDialog=null;localCode=""
        if(showHome&&!isFinishing&&!isDestroyed)home(message)
    }
    override fun onDestroy(){leave(showHome=false);handler.removeCallbacksAndMessages(null);super.onDestroy()}
}
