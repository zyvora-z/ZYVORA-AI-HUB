package com.zyvora.aihub

interface NativeCallbacks {
    fun onToken(token: String)
    fun onLog(message: String)
}

object NativeEngine {
    init { System.loadLibrary("zyvora_llama") }
    external fun loadModel(path: String, contextSize: Int, callbacks: NativeCallbacks): Boolean
    external fun generate(prompt: String, maxTokens: Int, callbacks: NativeCallbacks): String
    external fun stop()
    external fun release()
}