package com.zyvora.aihub

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var chat: TextView
    private lateinit var input: EditText
    private var loaded = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8,18,34)
        window.navigationBarColor = Color.rgb(8,18,34)
        val root = LinearLayout(this).apply { orientation=1; setPadding(20,28,20,16); setBackgroundColor(Color.rgb(8,18,34)) }
        root.addView(TextView(this).apply { text="ZYVORA  /  AI HUB"; textSize=24f; setTextColor(Color.WHITE); setTypeface(null,1) })
        root.addView(TextView(this).apply { text="LOCAL INTELLIGENCE • OFFLINE"; textSize=11f; setTextColor(Color.rgb(0,200,255)); setPadding(0,4,0,18) })
        status=TextView(this).apply { text="No model loaded"; setTextColor(Color.LTGRAY); setPadding(12,14,12,14); setBackgroundColor(Color.rgb(17,32,54)) }
        root.addView(status)
        root.addView(Button(this).apply { text="SELECT GGUF MODEL"; setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="*/*" },41)
        }})
        val scroll=ScrollView(this)
        chat=TextView(this).apply { text="Welcome. Select a GGUF model from your device."; textSize=15f; setTextColor(Color.WHITE); setPadding(12,18,12,18) }
        scroll.addView(chat); root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        input=EditText(this).apply { hint="Message your local model"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        root.addView(input)
        root.addView(Button(this).apply { text="SEND"; setOnClickListener { sendMessage() } })
        setContentView(root)
    }
    @Deprecated("Deprecated in Android")
    override fun onActivityResult(req:Int,res:Int,data:Intent?) {
        super.onActivityResult(req,res,data)
        if(req!=41 || res!=RESULT_OK) return
        val uri=data?.data ?: return
        status.text="Copying and loading model..."
        worker.execute {
            try {
                val target=File(cacheDir,"active-model.gguf")
                contentResolver.openInputStream(uri)!!.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
                val ok=NativeEngine.loadModel(target.absolutePath,2048)
                runOnUiThread { loaded=ok; status.text=if(ok) "Model ready • offline" else "Model load failed"; if(ok) chat.append("\n\n[System] Model loaded.") }
            } catch(e:Exception) { runOnUiThread { status.text="Error: "+e.message } }
        }
    }
    private fun sendMessage() {
        val q=input.text.toString().trim()
        if(q.isEmpty()) return
        if(!loaded) { status.text="Load a GGUF model first"; return }
        input.setText(""); chat.append("\n\nYou: "+q+"\n\nZYVORA: "); status.text="Generating..."
        worker.execute {
            try { val answer=NativeEngine.generate(q,192); runOnUiThread { chat.append(answer); status.text="Ready • Local inference" } }
            catch(e:Exception) { runOnUiThread { status.text="Generation error: "+e.message } }
        }
    }
    override fun onDestroy() { if(loaded) worker.execute { NativeEngine.release() }; worker.shutdown(); super.onDestroy() }
}
