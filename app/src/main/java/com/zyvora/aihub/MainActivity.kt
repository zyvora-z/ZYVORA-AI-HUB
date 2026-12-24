package com.zyvora.aihub

import android.app.Activity
import android.app.AlertDialog
import android.app.ActivityManager
import android.os.Build
import android.os.StatFs
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("zyvora_hub", MODE_PRIVATE) }
    private val bg = Color.rgb(13, 17, 23)
    private val surface = Color.rgb(25, 30, 38)
    private val surface2 = Color.rgb(33, 39, 49)
    private val accent = Color.rgb(16, 163, 127)
    private val white = Color.rgb(236, 239, 243)
    private val muted = Color.rgb(155, 165, 178)
    private val fa = Locale.getDefault().language == "fa"
    private val rtl get() = if (fa) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    private lateinit var root: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var status: TextView
    private lateinit var chatArea: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var promptInput: EditText
    private lateinit var modelLabel: TextView
    private lateinit var stopButton: TextView
    private var responseStarted = false
    private lateinit var logsLabel: TextView
    private var currentPage = "Chat"
    private var loaded = false
    private var generating = false
    private var modelPath = ""
    private var modelName = ""
    private var mode = "Balanced"
    private var maxTokens = 192
    private var showThinking = true
    private var inThinking = false
    private val streamBuffer = StringBuilder()
    private val logLines = mutableListOf<String>()
    private val messages = mutableListOf<Pair<String,String>>()
    private val archived = mutableListOf<List<Pair<String,String>>>()
    private val callbacks = object : NativeCallbacks {
        override fun onToken(token: String) { runOnUiThread { consumeToken(token) } }
        override fun onLog(message: String) { addLog(message) }
    }

    private fun s(en: String, faText: String) = if (fa) faText else en
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.layoutDirection = rtl
        modelPath = prefs.getString("model_path", "") ?: ""
        modelName = prefs.getString("model_name", "") ?: ""
        if (modelPath.isBlank()) {
            val legacy = File(filesDir, "active-model.gguf")
            if (legacy.exists()) { modelPath = legacy.absolutePath; modelName = legacy.name; prefs.edit().putString("model_path", modelPath).putString("model_name", modelName).apply() }
        }
        mode = prefs.getString("mode", "Balanced") ?: "Balanced"
        loadHistory()
        buildShell()
        showPage("Chat")
        showDemoNoticeIfNeeded()
        addLog("ZYVORA AI Hub initialized • locale=${Locale.getDefault().language}")
        if (modelPath.isNotBlank() && File(modelPath).exists()) {
            status.text = s("Saved model found • tap Load", "مدل ذخیره‌شده پیدا شد • بارگذاری را بزن")
        } else if (modelPath.isNotBlank()) {
            status.text = s("Previous model path unavailable • choose it again", "مسیر مدل قبلی در دسترس نیست • دوباره انتخابش کن")
        }
    }

    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun shape(color:Int, radius:Float=18f, stroke:Int=0): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius=dp(radius.toInt()).toFloat(); if(stroke!=0) setStroke(dp(1),stroke) }
    private fun text(value:String,size:Float=14f,color:Int=white,bold:Boolean=false):TextView =
        TextView(this).apply { text=value; textSize=size; setTextColor(color); if(bold)setTypeface(null,Typeface.BOLD); setPadding(dp(2),dp(3),dp(2),dp(3)); textDirection=View.TEXT_DIRECTION_FIRST_STRONG; includeFontPadding=false; setLineSpacing(dp(3).toFloat(),1.0f) }
    private fun label(value:String,size:Float=14f,color:Int=white,bold:Boolean=false)=text(value,size,color,bold)
    private fun button(value:String, action:()->Unit, primary:Boolean=false):TextView =
        TextView(this).apply { text=value; textSize=13f; gravity=Gravity.CENTER; setTextColor(white); setPadding(dp(15),dp(12),dp(15),dp(12)); background=shape(if(primary) accent else surface2,14f); setOnClickListener{action()} }
    private fun card():LinearLayout=LinearLayout(this).apply { orientation=1; setPadding(dp(15),dp(14),dp(15),dp(14)); background=shape(surface,18f); layoutDirection=rtl }
    private fun gap(h:Int)=View(this).apply { layoutParams=LinearLayout.LayoutParams(1,dp(h)) }

    private fun buildShell(){
        root=LinearLayout(this).apply{orientation=1;setBackgroundColor(bg);layoutDirection=rtl}
        val top=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(18),dp(12),dp(18),dp(10))}
        val mark=ImageView(this).apply{ setImageResource(R.drawable.ic_zyvora);scaleType=ImageView.ScaleType.FIT_CENTER;layoutParams=LinearLayout.LayoutParams(dp(50),dp(50)) }
        top.addView(mark)
        val brand=LinearLayout(this).apply{orientation=1;setPadding(dp(11),0,0,0)}
        brand.addView(label("ZYVORA",19f,white,true))
        brand.addView(label("AI WORKSPACE",9f,muted,true))
        top.addView(brand,LinearLayout.LayoutParams(0,-2,1f))
        top.addView(button("＋", {newChat()},false).apply{textSize=20f;setPadding(dp(12),dp(7),dp(12),dp(7))})
        root.addView(top)
        status=label(s("No model loaded","مدلی بارگذاری نشده"),11f,muted)
        status.setPadding(dp(20),dp(4),dp(20),dp(8))
        root.addView(status)
        body=LinearLayout(this).apply{orientation=1;setPadding(dp(14),dp(4),dp(14),dp(8));layoutDirection=rtl}
        root.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        val nav=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER;setPadding(dp(7),dp(8),dp(7),dp(8));setBackgroundColor(surface);layoutDirection=rtl}
        listOf("Chat","Models","History","Logs","Settings").forEach { p ->
            nav.addView(TextView(this).apply{
                text=when(p){"Chat"->s("Chat","گفتگو");"Models"->s("Models","مدل‌ها");"History"->s("History","تاریخچه");"Logs"->s("Logs","گزارش‌ها");else->s("Settings","تنظیمات")}
                textSize=11f;gravity=Gravity.CENTER;setTextColor(white);setPadding(dp(4),dp(12),dp(4),dp(12))
                setOnClickListener{showPage(p)}
            },LinearLayout.LayoutParams(0,-2,1f))
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun showPage(name:String){
        currentPage=name;body.removeAllViews()
        when(name){
            "Chat"->chatPage()
            "Models"->modelsPage()
            "History"->historyPage()
            "Logs"->logsPage()
            else->settingsPage()
        }
    }
    private fun heading(title:String,sub:String){
        body.addView(label(title,22f,white,true));body.addView(label(sub,11f,muted));body.addView(gap(12))
    }

    private fun chatPage(){
        heading(s("How can I help?","چطور می‌تونم کمکت کنم؟"),s("Your private AI. Runs on your device.","هوش مصنوعی خصوصی؛ روی دستگاه خودت اجرا می‌شود."))
        val statusCard=card()
        statusCard.addView(label(if(modelName.isBlank())s("No model selected","مدلی انتخاب نشده") else modelName,13f,white,true))
        statusCard.addView(label(if(loaded)s("● Model ready","● مدل آماده است") else s("Select or download a GGUF model","یک مدل GGUF انتخاب یا دانلود کن"),11f,if(loaded)accent else muted))
        body.addView(statusCard)
        chatScroll=ScrollView(this).apply{isFillViewport=true}
        chatArea=LinearLayout(this).apply{orientation=1;setPadding(0,dp(12),0,dp(12));layoutDirection=rtl}
        chatScroll.addView(chatArea)
        body.addView(chatScroll,LinearLayout.LayoutParams(-1,0,1f))
        messages.forEach{(role,msg)->addBubble(role,msg,false)}
        val composer=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(8),dp(10),dp(8));background=shape(surface,20f)}
        promptInput=EditText(this).apply{
            hint=s("Message ZYVORA…","پیام به ZYVORA…");setTextColor(white);setHintTextColor(muted);textSize=15f
            setBackgroundColor(Color.TRANSPARENT);minLines=1;maxLines=5;gravity=Gravity.TOP or Gravity.START;layoutDirection=rtl
        }
        composer.addView(promptInput,LinearLayout.LayoutParams(-1,-2))
        val actions=LinearLayout(this).apply{orientation=0;gravity=Gravity.CENTER_VERTICAL}
        actions.addView(label(mode,11f,muted),LinearLayout.LayoutParams(0,-2,1f))
        stopButton=button(s("Stop","توقف"),{stopGeneration()}).apply { visibility=if(generating) View.VISIBLE else View.GONE }
        actions.addView(stopButton)
        actions.addView(View(this).apply{layoutParams=LinearLayout.LayoutParams(dp(6),1)})
        actions.addView(button("↑",{sendMessage()},true).apply{textSize=20f})
        composer.addView(actions)
        body.addView(composer)
    }

    private fun showDemoNoticeIfNeeded(){
        if(prefs.getBoolean("hide_demo_notice",false)) return
        val content=LinearLayout(this).apply{
            orientation=1
            setPadding(dp(22),dp(8),dp(22),0)
            layoutDirection=rtl
        }
        content.addView(label(
            s("This is a demo version. It may contain bugs or unfinished features, but it is functional and can be used. Thank you for testing ZYVORA AI Hub.",
              "این نسخه دمو است و ممکن است باگ یا بعضی قابلیت‌های ناقص داشته باشد؛ اما قابل اجرا و استفاده است. ممنون که ZYVORA AI Hub را آزمایش می‌کنی."),
            14f,white
        ))
        content.addView(gap(14))
        val dontShow=CheckBox(this).apply{
            text=s("Don't show this again","دیگه نمایش نده")
            setTextColor(white)
            buttonTintList=android.content.res.ColorStateList.valueOf(accent)
        }
        content.addView(dontShow)
        AlertDialog.Builder(this)
            .setTitle(s("Demo version","نسخه دمو"))
            .setView(content)
            .setPositiveButton(s("OK","تأیید")){_,_-> 
                if(dontShow.isChecked) prefs.edit().putBoolean("hide_demo_notice",true).apply()
            }
            .setCancelable(false)
            .show()
    }

    private fun addWelcome(){
        val c=card();c.addView(label(s("Welcome to ZYVORA AI","به ZYVORA AI خوش آمدی"),16f,white,true))
        c.addView(label(s("Choose a local model or get a recommendation from Hugging Face to start chatting.","برای شروع، یک مدل محلی انتخاب کن یا از Hugging Face پیشنهاد مدل بگیر."),13f,muted))
        chatArea.addView(c)
    }
    private fun addBubble(role:String,content:String,save:Boolean=true){
        val isUser=role=="user"
        val wrap=LinearLayout(this).apply{orientation=1;gravity=if(isUser)Gravity.END else Gravity.START;setPadding(0,dp(6),0,dp(6));layoutParams=LinearLayout.LayoutParams(-1,-2)}
        val bubble=LinearLayout(this).apply{orientation=1;setPadding(dp(13),dp(10),dp(13),dp(8));background=shape(if(isUser)Color.rgb(35,52,59) else surface,17f);layoutDirection=rtl}
        bubble.addView(label(if(isUser)s("You","شما") else "ZYVORA",10f,if(isUser)accent else muted,true))
        val contentView=label(content,15f,white).apply { setTextIsSelectable(true); setLineSpacing(dp(4).toFloat(),1.0f); gravity=if(isUser)Gravity.END else Gravity.START }
        bubble.addView(contentView,LinearLayout.LayoutParams(-1,-2))
        val tools=LinearLayout(this).apply{gravity=Gravity.END}
        tools.addView(button(s("Copy","کپی"),{copy(content)},false).apply{ textSize=10f;setPadding(dp(9),dp(5),dp(9),dp(5)) })
        if(isUser) tools.addView(button(s("Edit","ویرایش"),{editMessage(content)},false).apply{textSize=10f;setPadding(dp(9),dp(5),dp(9),dp(5))})
        else tools.addView(button(s("Regenerate","تولید دوباره"),{regenerateLast()},false).apply{textSize=10f;setPadding(dp(9),dp(5),dp(9),dp(5))})
        bubble.addView(tools)
        val bubbleWidth=minOf((resources.displayMetrics.widthPixels*0.88f).toInt(),dp(620))
        wrap.addView(bubble,LinearLayout.LayoutParams(bubbleWidth,-2))
        chatArea.addView(wrap)
        if(save){messages.add(role to content);saveHistory()}
        chatScroll.post{chatScroll.fullScroll(View.FOCUS_DOWN)}
    }
    private fun addAssistantStreaming(){
        val wrap=LinearLayout(this).apply{orientation=1;gravity=Gravity.START;setPadding(0,dp(6),0,dp(6));layoutParams=LinearLayout.LayoutParams(-1,-2)}
        val bubble=LinearLayout(this).apply{orientation=1;setPadding(dp(13),dp(10),dp(13),dp(10));background=shape(surface,17f)}
        bubble.addView(label("ZYVORA",10f,accent,true))
        val answer=label("",15f,white).apply { setTextIsSelectable(true); setLineSpacing(dp(4).toFloat(),1.0f) };answer.tag="stream_answer";bubble.addView(answer,LinearLayout.LayoutParams(-1,-2))
        val tools=LinearLayout(this).apply{gravity=Gravity.END}
        tools.addView(button(s("Regenerate","تولید دوباره"),{regenerateLast()},false).apply{textSize=10f;setPadding(dp(9),dp(5),dp(9),dp(5))})
        bubble.addView(tools)
        val bubbleWidth=minOf((resources.displayMetrics.widthPixels*0.88f).toInt(),dp(620))
        wrap.addView(bubble,LinearLayout.LayoutParams(bubbleWidth,-2))
        chatArea.addView(wrap)
    }
    private fun appendAnswer(v:String){
        val t=findViewByTagDeep(chatArea,"stream_answer") as? TextView ?: return
        t.append(v);chatScroll.post{chatScroll.fullScroll(View.FOCUS_DOWN)}
    }
    private fun findViewByTagDeep(v:View,tag:String):View?{
        if(v.tag==tag)return v
        if(v is android.view.ViewGroup)for(i in 0 until v.childCount)findViewByTagDeep(v.getChildAt(i),tag)?.let{return it}
        return null
    }

    private fun modelsPage(){
        heading(s("Model library","کتابخانه مدل‌ها"),s("Find, download and run GGUF models locally.","مدل‌های GGUF را پیدا، دانلود و محلی اجرا کن."))
        val active=card();active.addView(label(s("ACTIVE MODEL","مدل فعال"),10f,accent,true))
        modelLabel=label(if(modelName.isBlank())s("No model selected","مدلی انتخاب نشده") else modelName,14f,white,true);active.addView(modelLabel)
        active.addView(label(modelPath,10f,muted))
        active.addView(gap(8))
        active.addView(button(s("Load saved model","بارگذاری مدل ذخیره‌شده"),{loadSavedModel()},true))
        body.addView(active);body.addView(gap(10))
        body.addView(button(s("Browse GGUF on device","انتخاب فایل GGUF از دستگاه"),{pickModel()},false))
        body.addView(gap(8))
        body.addView(button(s("Recommend models from Hugging Face","پیشنهاد مدل از Hugging Face"),{recommendModels()},true))
        body.addView(gap(7))
        body.addView(button(s("Ask ChatGPT to choose for this phone","از ChatGPT برای انتخاب مدل کمک بگیر"),{askChatGPTForModel()},false))
        body.addView(gap(8))
        val warning=card()
        warning.addView(label(s("Local AI uses your phone's hardware","هشدار اجرای مدل محلی"),12f,Color.rgb(255,190,90),true))
        warning.addView(label(s("Running a local model can heavily use RAM, CPU and battery, make the phone warm, slow down other apps, or cause the app to close. Larger models are not always better. Choose a model that fits your available memory.","اجرای مدل محلی می‌تواند RAM، پردازنده و باتری گوشی را زیاد درگیر کند؛ باعث داغ‌شدن، کندی برنامه‌های دیگر یا بسته‌شدن برنامه شود. مدل بزرگ‌تر همیشه بهتر نیست؛ مدلی متناسب با حافظه آزاد انتخاب کن."),11f,muted))
        body.addView(warning);body.addView(gap(8))
        body.addView(label(s("Known locations","مسیرهای شناخته‌شده"),13f,white,true))
        val paths=listOf("/storage/emulated/0/ZYVORA/AI/models","/storage/emulated/0/Download","/storage/emulated/0/Downloads",filesDir.absolutePath)
        paths.forEach{p->val f=File(p);if(f.exists()){f.listFiles()?.filter{it.isFile&&it.extension.equals("gguf",true)}?.forEach{file->
            body.addView(button(file.name+" • "+(file.length()/1024/1024)+" MB",{importLocal(file)},false));body.addView(gap(5))
        }}}
        body.addView(gap(8));body.addView(label(s("Hugging Face downloads need an internet connection. Very large models may exceed your phone's memory.","دانلود از Hugging Face به اینترنت نیاز دارد. مدل‌های خیلی بزرگ ممکن است از حافظه گوشی بیشتر باشند."),11f,muted))
    }

    private fun pickModel(){
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="application/octet-stream";addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)},41)
    }
    private fun importLocal(file:File){
        if(!file.exists())return
        modelPath=file.absolutePath;modelName=file.name
        prefs.edit().putString("model_path",modelPath).putString("model_name",modelName).apply()
        loadSavedModel()
    }
    private fun loadSavedModel(){
        val f=File(modelPath)
        if(!f.exists()){status.text=s("Model file not found. Select it again.","فایل مدل پیدا نشد؛ دوباره انتخابش کن.");return}
        status.text=s("Loading model…","در حال بارگذاری مدل…")
        worker.execute{
            val ok=NativeEngine.loadModel(f.absolutePath,2048,callbacks)
            runOnUiThread{loaded=ok;status.text=if(ok)s("Model ready • offline","مدل آماده است • آفلاین") else s("Model load failed","بارگذاری مدل ناموفق بود");if(currentPage=="Models")showPage("Models")}
        }
    }
    private fun recommendModels(){
        status.text=s("Searching Hugging Face…","در حال جست‌وجو در Hugging Face…")
        worker.execute{
            try{
                val list=HuggingFaceClient.recommend()
                runOnUiThread{
                    status.text=s("Hugging Face recommendations","پیشنهادهای Hugging Face")
                    val box=LinearLayout(this).apply{orientation=1;setPadding(dp(12),dp(12),dp(12),dp(12));background=shape(surface,18f)}
                    list.forEach{m->
                        box.addView(label(m.name,14f,white,true));box.addView(label(m.repo,10f,muted))
                        box.addView(button(s("View GGUF files","نمایش فایل‌های GGUF"),{showHfFiles(m.repo)},true));box.addView(gap(8))
                    }
                    body.removeAllViews();body.addView(label(s("Recommended models","مدل‌های پیشنهادی"),20f,white,true))
                    val sc=ScrollView(this);sc.addView(box);body.addView(sc)
                    body.addView(button(s("Back to models","بازگشت به مدل‌ها"),{showPage("Models")}))
                }
            }catch(e:Exception){addLog("Hugging Face search failed: ${e.message}");runOnUiThread{status.text=s("Hugging Face unavailable. Check your connection.","Hugging Face در دسترس نیست؛ اینترنت را بررسی کن.")}}
        }
    }
    private fun showHfFiles(repo:String){
        status.text=s("Reading repository…","در حال خواندن مخزن…")
        worker.execute{
            try{
                val files=HuggingFaceClient.ggufFiles(repo)
                runOnUiThread{
                    body.removeAllViews();body.addView(label(repo,15f,accent,true))
                    val sc=ScrollView(this);val list=LinearLayout(this).apply{orientation=1}
                    files.forEach{f->list.addView(button(f.name+" • "+f.sizeLabel,{downloadModel(repo,f.name)},false));list.addView(gap(6))}
                    sc.addView(list);body.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
                    body.addView(button(s("Back","بازگشت"),{recommendModels()}))
                }
            }catch(e:Exception){runOnUiThread{status.text="HF: ${e.message}"}}
        }
    }
    private fun downloadModel(repo:String,file:String){
        status.text=s("Downloading model…","در حال دانلود مدل…")
        worker.execute{
            try{
                val dest=File(filesDir,"models").apply{mkdirs()}
                val target=File(dest,file)
                HuggingFaceClient.download(repo,file,target){done,total->runOnUiThread{status.text=if(total>0)s("Downloading ${done/1024/1024} / ${total/1024/1024} MB","دانلود ${done/1024/1024} / ${total/1024/1024} مگابایت") else s("Downloaded ${done/1024/1024} MB","دانلود شده ${done/1024/1024} مگابایت")}}
                runOnUiThread{modelPath=target.absolutePath;modelName=file;prefs.edit().putString("model_path",modelPath).putString("model_name",modelName).apply();status.text=s("Download complete • loading model","دانلود کامل شد • بارگذاری مدل");loadSavedModel()}
            }catch(e:Exception){addLog("Model download error: ${e.message}");runOnUiThread{status.text=s("Download failed: ${e.message}","خطا در دانلود: ${e.message}")}}
        }
    }

    private fun historyPage(){
        heading(s("Your conversations","گفتگوهای شما"),s("Saved locally on this device.","به‌صورت محلی روی همین دستگاه ذخیره می‌شوند."))
        if(archived.isEmpty() && messages.isEmpty()){body.addView(label(s("No conversation history yet.","هنوز تاریخچه‌ای وجود ندارد."),13f,muted));return}
        val sc=ScrollView(this);val list=LinearLayout(this).apply{orientation=1}
        val all=archived.toMutableList()
        if(messages.isNotEmpty()) all.add(messages.toList())
        all.asReversed().forEachIndexed{idx,session->
            val first=session.firstOrNull{it.first=="user"}?.second.orEmpty()
            val count=session.count{it.first=="user"}
            val c=card();c.addView(label(first.take(100).ifBlank{s("Conversation","گفتگو")},14f,white,true))
            c.addView(label("$count "+s("messages","پیام"),10f,muted))
            c.addView(button(s("Open conversation","باز کردن گفتگو"),{
                messages.clear();messages.addAll(session);saveHistory();showPage("Chat")
            },true))
            list.addView(c);list.addView(gap(7))
        }
        sc.addView(list);body.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
        body.addView(button(s("Clear all history","پاک کردن همه تاریخچه"),{archived.clear();messages.clear();saveHistory();showPage("History")}))
    }
    private fun logsPage(){
        heading(s("Runtime logs","گزارش اجرای برنامه"),s("Native engine • model loading • downloads","موتور محلی • بارگذاری مدل • دانلود"))
        val sc=ScrollView(this)
        logsLabel=label(logLines.joinToString("\n"),11f,Color.rgb(170,210,195))
        logsLabel.setPadding(dp(12),dp(12),dp(12),dp(12))
        logsLabel.background=shape(Color.rgb(8,13,18),14f)
        sc.addView(logsLabel)
        body.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
        body.addView(button(s("Clear logs","پاک کردن گزارش‌ها"),{logLines.clear();logsLabel.text=""}))
    }
    private fun settingsPage(){
        heading(s("Settings","تنظیمات"),s("Personalize local inference.","تنظیم اجرای مدل محلی."))
        val c=card();c.addView(label(s("Response mode","حالت پاسخ"),14f,white,true))
        val modes=listOf("Fast","Balanced","Deep","Auto")
        modes.forEach{m->c.addView(button((if(mode==m)"✓  " else "")+m,{mode=m;maxTokens=when(m){"Fast"->96;"Deep"->384;"Auto"->192;else->192};prefs.edit().putString("mode",mode).apply();showPage("Settings")},mode==m));c.addView(gap(5))}
        body.addView(c);body.addView(gap(10))
        val think=CheckBox(this).apply{text=s("Show Thinking when model emits it","نمایش Thinking در صورت خروجی مدل");setTextColor(white);isChecked=showThinking;buttonTintList=android.content.res.ColorStateList.valueOf(accent);setOnCheckedChangeListener{_,v->showThinking=v}}
        body.addView(think)
        body.addView(gap(12))
        val support=card();support.addView(label(s("ZYVORA SUPPORT","پشتیبانی ZYVORA"),11f,accent,true))
        support.addView(label("zyvoraoffical0@gmail.com",14f,white));support.addView(button(s("Copy support email","کپی ایمیل"),{copy("zyvoraoffical0@gmail.com")}))
        support.addView(label("@zyvora_support",14f,white));support.addView(button(s("Copy support ID","کپی آیدی پشتیبانی"),{copy("@zyvora_support")}))
        support.addView(label("Build. Create. Innovate.",11f,muted))
        body.addView(support)
    }

    private fun sendMessage(){
        val q=promptInput.text.toString().trim();if(q.isEmpty())return
        if(!loaded){status.text=s("Load a real GGUF model first.","اول یک مدل واقعی GGUF بارگذاری کن.");return}
        if(generating)return
        promptInput.setText("")
        startGeneration(q,true)
    }
    private fun startGeneration(q:String,addUser:Boolean){
        if(!loaded||generating)return
        if(addUser)addBubble("user",q)
        addAssistantStreaming()
        generating=true
        if(::stopButton.isInitialized) stopButton.visibility=View.VISIBLE
        status.text=s("Generating locally…","در حال تولید پاسخ محلی…")
        inThinking=false;responseStarted=false;streamBuffer.setLength(0)
        val languageRule = responseLanguageInstruction(q)
        val system = "You are ZYVORA AI, a multilingual local assistant.\n" +
            "CRITICAL LANGUAGE RULE: " + languageRule + "\n" +
            "The phone and app interface language is irrelevant. Answer the latest user message in its language, even if earlier messages used another language. " +
            "If the user writes 'hello', answer in English, not Persian. Never translate unless asked. " +
            "Do not repeat words or phrases in a loop. Answer directly and stop when complete. " +
            "Do not add generic introductions, unsolicited offers, or satisfaction questions.";
        val history=messages.takeLast(12).joinToString(""){(r,t)->"<|im_start|>${if(r=="user")"user" else "assistant"}\n$t<|im_end|>\n"}
        val prompt="<|im_start|>system\n$system<|im_end|>\n"+history+"<|im_start|>assistant\n"
        // Qwen3 supports /no_think after the assistant header. Keep internal reasoning out of user-visible chat.
        val finalPrompt=prompt.removeSuffix("<|im_start|>assistant\n")+"<|im_start|>assistant\n/no_think\n"
        worker.execute{
            try{
                val result=NativeEngine.generate(finalPrompt,maxTokens,callbacks)
                runOnUiThread{
                    generating=false
                    if(::stopButton.isInitialized) stopButton.visibility=View.GONE
                    status.text=s("Ready • local inference","آماده • اجرای محلی")
                    val answer=findViewByTagDeep(chatArea,"stream_answer") as? TextView
                    val raw=result.trim().ifBlank { streamBuffer.toString().trim() }
                    val clean=cleanModelOutput(raw).ifBlank { s("[No response generated. Check Logs.]","[پاسخی تولید نشد؛ گزارش‌ها را بررسی کن.]") }
                    streamBuffer.setLength(0)
                    answer?.text=clean
                    messages.add("assistant" to clean)
                    saveHistory()
                }
            }catch(e:Exception){addLog("Generation error: ${e.message}");runOnUiThread{generating=false;streamBuffer.setLength(0);if(::stopButton.isInitialized) stopButton.visibility=View.GONE;status.text=s("Generation failed","تولید پاسخ ناموفق بود")}}
        }
    }
    private fun regenerateLast(){
        if(generating||!loaded)return
        val lastUser=messages.indexOfLast{it.first=="user"}
        if(lastUser<0)return
        val q=messages[lastUser].second
        while(messages.size>lastUser+1)messages.removeAt(messages.lastIndex)
        saveHistory();showPage("Chat");startGeneration(q,false)
    }
    private fun editMessage(value:String){
        if(generating)return
        val index=messages.indexOfLast{it.first=="user"&&it.second==value}
        if(index<0)return
        while(messages.size>index)messages.removeAt(messages.lastIndex)
        saveHistory();showPage("Chat")
        promptInput.setText(value);promptInput.setSelection(value.length);promptInput.requestFocus()
        status.text=s("Edit your message, then send it again.","پیامت را ویرایش کن و دوباره بفرست.")
    }
    private fun askChatGPTForModel(){
        copy(buildDevicePrompt())
        try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com")))}catch(e:Exception){status.text=s("Prompt copied. Open ChatGPT and paste it.","پرامپت کپی شد؛ ChatGPT را باز کن و آن را جای‌گذاری کن.")}
    }
    private fun buildDevicePrompt():String{
        val am=getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mem=ActivityManager.MemoryInfo();am.getMemoryInfo(mem)
        val stat=StatFs(filesDir.absolutePath)
        val totalStorage=stat.totalBytes/1024/1024/1024
        val freeStorage=stat.availableBytes/1024/1024/1024
        val abi=Build.SUPPORTED_ABIS.joinToString(", ")
        return """I want you to recommend a GGUF language model that can run locally on my Android phone using llama.cpp.
Please assess hardware limits and recommend realistic model sizes and quantizations. Do not assume that all RAM or storage is available to the model.

Device information:
- Manufacturer: ${Build.MANUFACTURER}
- Model: ${Build.MODEL}
- Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
- Supported ABI: $abi
- Total RAM: ${mem.totalMem/1024/1024} MB
- Available RAM right now: ${mem.availMem/1024/1024} MB
- App storage volume total: ${totalStorage} GB
- App storage volume available: ${freeStorage} GB
- Current selected model: ${modelName.ifBlank{"None"}}
- Inference engine: llama.cpp, GGUF

Please:
1. Recommend 3-5 specific GGUF models and quantizations, ranked for this device.
2. Estimate RAM usage, download size, context length and expected speed qualitatively.
3. Identify models that are too large or risky for this phone.
4. Prefer reliable instruction-tuned models and multilingual/Persian ability.
5. Explain trade-offs and provide Hugging Face search terms.
Do not claim benchmark precision without measurements."""
    }
    private fun responseLanguageInstruction(message:String):String {
        var latin=0; var arabic=0; var other=0
        message.codePoints().forEach { cp ->
            when {
                cp in 0x0041..0x005A || cp in 0x0061..0x007A -> latin++
                cp in 0x0600..0x06FF || cp in 0x0750..0x077F || cp in 0x08A0..0x08FF || cp in 0xFB50..0xFDFF || cp in 0xFE70..0xFEFF -> arabic++
                Character.isLetter(cp) -> other++
            }
        }
        return when {
            latin > 0 && latin >= arabic && latin >= other -> "Respond in English."
            arabic > 0 && arabic >= other -> "به زبان فارسی پاسخ بده."
            other > 0 -> "Reply in the same language as the latest user message."
            else -> if(fa) "به زبان فارسی پاسخ بده." else "Respond in English."
        }
    }

    private fun removeRepeatedSentences(value:String):String {
        val parts=value.split(Regex("(?<=[.!?؟])\\\\s*"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val unique=mutableListOf<String>()
        for(part in parts) {
            if(unique.lastOrNull()?.equals(part,true)!=true) unique.add(part)
        }
        return unique.joinToString(" ").trim()
    }

    private fun appendModelText(value:String){
        if(!responseStarted){
            val clean=value.trimStart()
            if(clean.isEmpty()) return
            responseStarted=true
            appendAnswer(clean)
        } else appendAnswer(value)
    }
    // Collect raw native output. Parse think tags only after generation so token boundaries cannot leak tags.
    private fun consumeToken(token:String){ streamBuffer.append(token) }

    private fun cleanModelOutput(value:String):String {
        var text=value
        text=text.replace(Regex("(?s)<think>.*?</think>")," ")
        text=text.replace("<think>"," ").replace("</think>"," ")
        text=text.replace(Regex("(?m)^\\s*/no_think\\s*$")," ")
        text=text.replace(Regex("\\s+")," ").trim()
        return removeRepeatedSentences(text)
    }
    private fun newChat(){if(generating)return;if(messages.isNotEmpty())archived.add(messages.toList());messages.clear();saveHistory();showPage("Chat")}
    private fun stopGeneration(){if(generating){NativeEngine.stop();status.text=s("Stopping…","در حال توقف…")}}
    private fun copy(v:String){(getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ZYVORA",v));status.text=s("Copied to clipboard","کپی شد")}
    private fun encodeSession(session:List<Pair<String,String>>):JSONArray{val a=JSONArray();session.forEach{(r,t)->a.put(JSONObject().put("role",r).put("text",t))};return a}
    private fun saveHistory(){val archive=JSONArray();archived.forEach{archive.put(encodeSession(it))};prefs.edit().putString("history",encodeSession(messages).toString()).putString("archive",archive.toString()).apply()}
    private fun decodeSession(a:JSONArray):List<Pair<String,String>>{val out=mutableListOf<Pair<String,String>>();for(i in 0 until a.length()){val o=a.getJSONObject(i);out.add(o.getString("role") to o.getString("text"))};return out}
    private fun loadHistory(){try{messages.addAll(decodeSession(JSONArray(prefs.getString("history","[]"))));val a=JSONArray(prefs.getString("archive","[]"));for(i in 0 until a.length())archived.add(decodeSession(a.getJSONArray(i)))}catch(_:Exception){}}
    private fun addLog(msg:String){val stamp=SimpleDateFormat("HH:mm:ss",Locale.US).format(Date());runOnUiThread{logLines.add("[$stamp] $msg");if(logLines.size>400)logLines.removeAt(0);if(::logsLabel.isInitialized && currentPage=="Logs")logsLabel.text=logLines.joinToString("\n")}}
    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){super.onActivityResult(requestCode,resultCode,data);if(requestCode!=41||resultCode!=RESULT_OK)return
        val uri=data?.data?:return
        try{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}catch(_:Exception){}
        status.text=s("Importing GGUF…","در حال وارد کردن GGUF…")
        worker.execute{try{
            val name=uri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf{it.endsWith(".gguf",true)}?: "imported-model.gguf"
            val dir=File(filesDir,"models").apply{mkdirs()};val dest=File(dir,name)
            contentResolver.openInputStream(uri)!!.use{src->dest.outputStream().use{out->src.copyTo(out)}}
            runOnUiThread{modelPath=dest.absolutePath;modelName=dest.name;prefs.edit().putString("model_path",modelPath).putString("model_name",modelName).apply();loadSavedModel()}
        }catch(e:Exception){runOnUiThread{status.text=s("Import failed: ${e.message}","وارد کردن ناموفق: ${e.message}")}}}
    }
    override fun onDestroy(){super.onDestroy();if(!isChangingConfigurations){try{NativeEngine.release()}catch(_:Exception){}};worker.shutdown()}
}
