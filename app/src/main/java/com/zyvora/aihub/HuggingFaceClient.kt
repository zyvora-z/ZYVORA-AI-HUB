package com.zyvora.aihub

import org.json.JSONArray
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
        c.setRequestProperty("User-Agent","ZYVORA-AI-Hub/1.1")
        try{if(c.responseCode !in 200..299)throw IllegalStateException("HTTP ${c.responseCode}");return c.inputStream.bufferedReader().use{it.readText()}}finally{c.disconnect()}
    }
    fun recommend():List<HfModel>{
        val q=URLEncoder.encode("Qwen3 GGUF","UTF-8")
        val a=JSONArray(get("https://huggingface.co/api/models?search=$q&filter=gguf&sort=downloads&direction=-1&limit=12"))
        val out=mutableListOf<HfModel>()
        for(i in 0 until a.length()){
            val o=a.getJSONObject(i);val id=o.optString("id")
            if(id.isNotBlank()&&!id.contains("uncensored",true))out.add(HfModel(id,id.substringAfterLast('/')))
        }
        if(out.isEmpty())return listOf(HfModel("Qwen/Qwen3-0.6B-GGUF","Qwen3 0.6B"),HfModel("Qwen/Qwen3-1.7B-GGUF","Qwen3 1.7B"))
        return out.take(8)
    }
    fun ggufFiles(repo:String):List<HfFile>{
        val a=JSONArray(get("https://huggingface.co/api/models/$repo"))
        val siblings=a.getJSONObject(0).optJSONArray("siblings")?:a.optJSONObject(0)?.optJSONArray("siblings")?:JSONArray()
        val out=mutableListOf<HfFile>()
        for(i in 0 until siblings.length()){
            val o=siblings.getJSONObject(i);val name=o.optString("rfilename")
            if(name.endsWith(".gguf",true)){
                val lfs=o.optJSONObject("lfs");out.add(HfFile(name,lfs?.optLong("size",0)?:o.optLong("size",0)))
            }
        }
        return out.sortedBy{it.size}.take(30)
    }
    fun download(repo:String,file:String,dest:File,onProgress:(Long,Long)->Unit){
        val encoded=file.split("/").joinToString("/") { URLEncoder.encode(it,"UTF-8").replace("+","%20") }
        val url="https://huggingface.co/$repo/resolve/main/$encoded?download=true"
        val c=URL(url).openConnection() as HttpURLConnection
        c.connectTimeout=30000;c.readTimeout=60000;c.instanceFollowRedirects=true
        c.setRequestProperty("User-Agent","ZYVORA-AI-Hub/1.1")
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
