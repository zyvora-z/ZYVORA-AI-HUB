package com.zyvora.aihub

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class HfModel(val repo:String,val name:String)
data class HfFile(val name:String,val size:Long){val sizeLabel:String get()=if(size>0)"${size/1024/1024} MB" else "size unknown"}

object HuggingFaceClient {
    private fun get(url:String):String{
        val c=URL(url).openConnection() as HttpURLConnection
        c.connectTimeout=20000;c.readTimeout=30000
        c.setRequestProperty("User-Agent","ZYVORA-AI-Hub/1.2")
        try{if(c.responseCode !in 200..299)throw IllegalStateException("HTTP ${c.responseCode}");return c.inputStream.bufferedReader().use{it.readText()}}finally{c.disconnect()}
    }

    private fun encode(value:String)=URLEncoder.encode(value,"UTF-8")

    /**
     * Search several GGUF terms instead of tying discovery to one model family.
     * Each query is isolated so a temporary HF/API failure does not discard
     * results already collected from the other queries.
     */
    fun recommend():List<HfModel>{
        val queries=listOf(
            "GGUF",
            "Qwen3 GGUF",
            "Qwen2.5 GGUF",
            "Llama GGUF",
            "Mistral GGUF",
            "Gemma GGUF",
            "Phi GGUF",
            "DeepSeek GGUF",
            "SmolLM GGUF"
        )
        val found=linkedMapOf<String,JSONObject>()
        for(query in queries){
            try{
                val url="https://huggingface.co/api/models?search=${encode(query)}&sort=downloads&direction=-1&limit=40"
                val models=JSONArray(get(url))
                for(i in 0 until models.length()){
                    val model=models.optJSONObject(i)?:continue
                    val id=model.optString("id").trim()
                    if(id.isBlank()||id.contains("uncensored",true)||id.contains("abliterated",true))continue
                    val tags=model.optJSONArray("tags")?:JSONArray()
                    var hasGgufTag=false
                    for(t in 0 until tags.length()){
                        if(tags.optString(t).equals("gguf",true)){hasGgufTag=true;break}
                    }
                    // Search results for the GGUF query can include repositories
                    // whose names omit GGUF but whose metadata explicitly tags them.
                    if(hasGgufTag||id.contains("gguf",true))found.putIfAbsent(id,model)
                }
            }catch(_:Exception){
                // Continue with the remaining search terms.
            }
        }
        val ranked=found.values.sortedByDescending{it.optLong("downloads",0L)}
        val out=ranked.map{model->
            val id=model.optString("id")
            HfModel(id,id.substringAfterLast('/'))
        }
        if(out.isNotEmpty())return out.take(40)
        // Keep useful known repositories as an offline/API-failure fallback.
        return listOf(
            HfModel("Qwen/Qwen3-0.6B-GGUF","Qwen3 0.6B"),
            HfModel("Qwen/Qwen3-1.7B-GGUF","Qwen3 1.7B")
        )
    }

    fun ggufFiles(repo:String):List<HfFile>{
        val model=JSONObject(get("https://huggingface.co/api/models/$repo"))
        val siblings=model.optJSONArray("siblings")?:JSONArray()
        val out=mutableListOf<HfFile>()
        for(i in 0 until siblings.length()){
            val o=siblings.getJSONObject(i);val name=o.optString("rfilename")
            if(name.endsWith(".gguf",true)){
                val lfs=o.optJSONObject("lfs");out.add(HfFile(name,lfs?.optLong("size",0)?:o.optLong("size",0)))
            }
        }
        return out.sortedBy{it.size}.take(50)
    }

    fun download(repo:String,file:String,dest:File,onProgress:(Long,Long)->Unit){
        val encoded=file.split("/").joinToString("/") { URLEncoder.encode(it,"UTF-8").replace("+","%20") }
        val url="https://huggingface.co/$repo/resolve/main/$encoded?download=true"
        val c=URL(url).openConnection() as HttpURLConnection
        c.connectTimeout=30000;c.readTimeout=60000;c.instanceFollowRedirects=true
        c.setRequestProperty("User-Agent","ZYVORA-AI-Hub/1.2")
        try{
            if(c.responseCode !in 200..299)throw IllegalStateException("HTTP ${c.responseCode}")
            val total=c.contentLengthLong
            c.inputStream.use{input->dest.outputStream().use{output->
                val b=ByteArray(1024*512);var done=0L;var n:Int
                while(input.read(b).also{n=it}!=-1){output.write(b,0,n);done+=n;if(done%(4L*1024*1024)<b.size)onProgress(done,total)}
            }}
        }catch(e:Exception){dest.delete();throw e}finally{c.disconnect()}
    }
}
