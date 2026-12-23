package com.zyvora.aihub
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity:Activity(){
 private val worker=Executors.newSingleThreadExecutor()
 private val bg=Color.rgb(8,18,34);private val panel=Color.rgb(17,32,54);private val cyan=Color.rgb(0,200,255)
 private lateinit var root:LinearLayout;private lateinit var page:LinearLayout;private lateinit var status:TextView
 private lateinit var chat:TextView;private lateinit var input:EditText;private lateinit var logsView:TextView;private lateinit var modelInfo:TextView
 private var loaded=false;private var modelName="No model selected";private var mode="Fast";private var contextSize=2048;private var maxTokens=96;private var showThinking=true
 private val logLines=mutableListOf<String>()
 private val callbacks=object:NativeCallbacks{
  override fun onToken(token:String){runOnUiThread{if(::chat.isInitialized)chat.append(token)}}
  override fun onLog(message:String){addLog(message)}
 }
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=bg;window.navigationBarColor=bg
  root=LinearLayout(this).apply{orientation=1;setBackgroundColor(bg)}
  val header=LinearLayout(this).apply{orientation=1;setPadding(20,16,20,10)}
  header.addView(TextView(this).apply{text="ZYVORA  /  AI HUB";textSize=23f;setTextColor(Color.WHITE);setTypeface(null,1)})
  header.addView(TextView(this).apply{text="LOCAL INTELLIGENCE • OFFLINE";textSize=10f;setTextColor(cyan)})
  status=TextView(this).apply{text="No model loaded";setTextColor(Color.LTGRAY);setPadding(12,10,12,10);setBackgroundColor(panel)}
  header.addView(status);root.addView(header)
  page=LinearLayout(this).apply{orientation=1;setPadding(16,8,16,8)};root.addView(page,LinearLayout.LayoutParams(-1,0,1f))
  val nav=LinearLayout(this).apply{gravity=Gravity.CENTER;setBackgroundColor(panel)}
  listOf("Chat","Models","Logs","Settings").forEach{label->nav.addView(Button(this).apply{text=label;isAllCaps=false;setTextColor(Color.WHITE);setOnClickListener{showPage(label)}},LinearLayout.LayoutParams(0,-2,1f))}
  root.addView(nav);setContentView(root);showPage("Chat");addLog("ZYVORA AI Hub started.")
 }
 private fun title(t:String,s:String?=null){page.removeAllViews();page.addView(TextView(this).apply{text=t;textSize=21f;setTextColor(Color.WHITE);setTypeface(null,1);setPadding(0,4,0,4)});if(s!=null)page.addView(TextView(this).apply{text=s;textSize=12f;setTextColor(cyan);setPadding(0,0,0,12)})}
 private fun showPage(name:String){when(name){
  "Chat"->{title("Chat","Private • Local • Offline");val sc=ScrollView(this);chat=TextView(this).apply{text="Welcome to ZYVORA AI Hub. Select a GGUF model to begin.";textSize=15f;setTextColor(Color.WHITE);setPadding(12,14,12,14)};sc.addView(chat);page.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
   input=EditText(this).apply{hint="Message your local model";setTextColor(Color.WHITE);setHintTextColor(Color.GRAY)};page.addView(input);page.addView(Button(this).apply{text="SEND";setOnClickListener{sendMessage()}})
  }
  "Models"->{title("Model Library","Manage local GGUF files");modelInfo=TextView(this).apply{text=modelName;textSize=14f;setTextColor(Color.WHITE);setPadding(12,16,12,16);setBackgroundColor(panel)};page.addView(modelInfo)
   page.addView(Button(this).apply{text="SELECT GGUF MODEL";setOnClickListener{startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},41)}})
   page.addView(Button(this).apply{text="OPEN CHAT";setOnClickListener{showPage("Chat")}})
  }
  "Logs"->{title("Runtime Logs","Live Kotlin + JNI + llama.cpp events");logsView=TextView(this).apply{text=logLines.joinToString("\n");textSize=12f;setTextColor(Color.rgb(190,220,235));setPadding(12,12,12,12)}
   val sc=ScrollView(this);sc.addView(logsView);page.addView(sc,LinearLayout.LayoutParams(-1,0,1f));page.addView(Button(this).apply{text="CLEAR LOGS";setOnClickListener{logLines.clear();logsView.text=""}})
  }
  "Settings"->settings()
 }}
 private fun settings(){title("Settings","Simple controls • Advanced options later")
  page.addView(TextView(this).apply{text="Performance mode";setTextColor(Color.WHITE);textSize=16f})
  val modes=listOf("Fast","Balanced","Deep","Auto");val sp=Spinner(this);sp.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,modes);sp.setSelection(modes.indexOf(mode).coerceAtLeast(0))
  sp.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){mode=modes[pos];maxTokens=when(mode){"Fast"->96;"Balanced"->192;"Deep"->384;else->192};addLog("Mode $mode; max tokens $maxTokens")}}
  page.addView(sp);page.addView(TextView(this).apply{text="Context length: Automatic ($contextSize)";setTextColor(Color.LTGRAY);setPadding(0,14,0,8)})
  page.addView(CheckBox(this).apply{text="Show Thinking markers";setTextColor(Color.WHITE);isChecked=showThinking;setOnCheckedChangeListener{_,v->showThinking=v;addLog("Thinking display: $v")}})
  page.addView(TextView(this).apply{text="Advanced engine parameters are reserved for a later release.";setTextColor(Color.GRAY);setPadding(0,18,0,0)})
 }
 private fun addLog(message:String){val line="[\${java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.US).format(java.util.Date())}] $message";runOnUiThread{logLines.add(line);if(logLines.size>500)logLines.removeAt(0);if(::logsView.isInitialized)logsView.text=logLines.joinToString("\n")}}
 @Deprecated("Deprecated in Android")
 override fun onActivityResult(req:Int,res:Int,data:Intent?){super.onActivityResult(req,res,data);if(req!=41||res!=RESULT_OK)return;val uri=data?.data?:return
  status.text="Copying GGUF model...";addLog("Copying selected model into app cache.")
  worker.execute{try{val target=File(cacheDir,"active-model.gguf");contentResolver.openInputStream(uri)!!.use{src->target.outputStream().use{dst->src.copyTo(dst)}}
   addLog("Copy complete: ${target.length()/1024/1024} MB");runOnUiThread{status.text="Loading model..."}
   val ok=NativeEngine.loadModel(target.absolutePath,contextSize,callbacks)
   runOnUiThread{loaded=ok;modelName=if(ok)target.name+" • "+target.length()/1024/1024+" MB" else "Load failed";status.text=if(ok)"Model ready • offline" else "Model load failed";if(ok&&::modelInfo.isInitialized)modelInfo.text=modelName;if(ok&&::chat.isInitialized)chat.append("\n\n[System] Model loaded and ready.")}
   addLog(if(ok)"Model ready." else "Model loading failed.")
  }catch(e:Exception){addLog("ERROR loading model: ${e.message}");runOnUiThread{status.text="Error: "+e.message}}}
 }
 private fun sendMessage(){val q=input.text.toString().trim();if(q.isEmpty())return;if(!loaded){status.text="Load a GGUF model first";return};input.setText("");chat.append("\n\nYou: $q\n\nZYVORA: ");status.text="Generating...";addLog("Prompt submitted. Mode=$mode")
  val prompt=if(mode=="Fast")"$q\n/no_think" else q
  worker.execute{try{val result=NativeEngine.generate(prompt,maxTokens,callbacks);runOnUiThread{status.text="Ready • Local inference";if(result.isBlank())chat.append("\n[No text returned]")}}catch(e:Exception){addLog("ERROR generation: ${e.message}");runOnUiThread{status.text="Generation error: "+e.message}}}
 }
 override fun onDestroy(){worker.execute{if(loaded)NativeEngine.release()};worker.shutdown();super.onDestroy()}
}