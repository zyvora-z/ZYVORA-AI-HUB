package com.zyvora.aihub
object NativeEngine {
    init { System.loadLibrary("zyvora_llama") }
    external fun loadModel(path: String, contextSize: Int): Boolean
    external fun generate(prompt: String, maxTokens: Int): String
    external fun release()
}
