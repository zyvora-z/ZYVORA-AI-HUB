#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <algorithm>
#include <thread>
#include <atomic>
#include <chrono>
#include "llama.h"
static llama_model *model=nullptr; static llama_context *ctx=nullptr; static const llama_vocab *vocab=nullptr; static std::mutex lock_model; static std::atomic<bool> stop_requested(false);
static void emit(JNIEnv* e,jobject cb,const char* method,const std::string& value){
 if(!cb)return; jclass c=e->GetObjectClass(cb); if(!c)return; jmethodID m=e->GetMethodID(c,method,"(Ljava/lang/String;)V");
 if(m){jstring s=e->NewStringUTF(value.c_str());e->CallVoidMethod(cb,m,s);e->DeleteLocalRef(s);} e->DeleteLocalRef(c);if(e->ExceptionCheck())e->ExceptionClear();
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_zyvora_aihub_NativeEngine_loadModel(JNIEnv* e,jobject,jstring path,jint nctx,jobject cb){
 std::lock_guard<std::mutex> g(lock_model); emit(e,cb,"onLog","Preparing model load...");
 if(ctx){llama_free(ctx);ctx=nullptr;} if(model){llama_model_free(model);model=nullptr;} vocab=nullptr;
 const char* p=e->GetStringUTFChars(path,nullptr); auto mp=llama_model_default_params();model=llama_model_load_from_file(p,mp);e->ReleaseStringUTFChars(path,p);
 if(!model){emit(e,cb,"onLog","ERROR: GGUF model load failed");return JNI_FALSE;}
 auto cp=llama_context_default_params();cp.n_ctx=(uint32_t)nctx;cp.n_batch=std::min((uint32_t)512,(uint32_t)nctx);
 cp.n_threads=std::max(2u,std::thread::hardware_concurrency()>2?std::thread::hardware_concurrency()-1:2u);cp.n_threads_batch=cp.n_threads;
 ctx=llama_init_from_model(model,cp);if(!ctx){emit(e,cb,"onLog","ERROR: context initialization failed");llama_model_free(model);model=nullptr;return JNI_FALSE;}
 vocab=llama_model_get_vocab(model);emit(e,cb,"onLog","Model and context ready.");return JNI_TRUE;
}
extern "C" JNIEXPORT jstring JNICALL Java_com_zyvora_aihub_NativeEngine_generate(JNIEnv* e,jobject,jstring text,jint limit,jobject cb){
 stop_requested.store(false);std::lock_guard<std::mutex> g(lock_model);if(!ctx||!vocab)return e->NewStringUTF("No model loaded");
 const char* s=e->GetStringUTFChars(text,nullptr);std::string prompt(s);e->ReleaseStringUTFChars(text,s);
 emit(e,cb,"onLog","Tokenizing prompt...");int n=-llama_tokenize(vocab,prompt.c_str(),(int32_t)prompt.size(),nullptr,0,true,true);
 if(n<=0)return e->NewStringUTF("Tokenization failed");std::vector<llama_token> toks(n);
 if(llama_tokenize(vocab,prompt.c_str(),(int32_t)prompt.size(),toks.data(),n,true,true)<0)return e->NewStringUTF("Tokenization failed");
 llama_memory_clear(llama_get_memory(ctx),true);auto batch=llama_batch_get_one(toks.data(),(int32_t)toks.size());
 if(llama_decode(ctx,batch)!=0){emit(e,cb,"onLog","ERROR: prompt evaluation failed");return e->NewStringUTF("Prompt evaluation failed");}
 auto sampler=llama_sampler_chain_init(llama_sampler_chain_default_params());
 // Penalize repeated recent tokens to reduce short-model repetition loops.
 llama_sampler_chain_add(sampler,llama_sampler_init_penalties(llama_vocab_n_tokens(vocab),64,1.15f,0.0f,0.0f));
 // Controlled sampling for instruction-tuned GGUF models.
 llama_sampler_chain_add(sampler,llama_sampler_init_top_k(40));
 llama_sampler_chain_add(sampler,llama_sampler_init_top_p(0.90f,1));
 llama_sampler_chain_add(sampler,llama_sampler_init_temp(0.65f));
 llama_sampler_chain_add(sampler,llama_sampler_init_dist(42));
 std::string out;char piece[512];emit(e,cb,"onLog","Generation started.");
 const auto started=std::chrono::steady_clock::now();
 int produced=0;for(int i=0;i<limit && !stop_requested.load();i++){auto token=llama_sampler_sample(sampler,ctx,-1);if(llama_vocab_is_eog(vocab,token))break;
 int k=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,true);if(k>0){std::string part(piece,k);out.append(part);emit(e,cb,"onToken",part);produced++;
 if(produced%16==0) emit(e,cb,"onLog","Generated "+std::to_string(produced)+" tokens.");}
 auto next=token;auto b=llama_batch_get_one(&next,1);if(llama_decode(ctx,b)!=0){emit(e,cb,"onLog","WARNING: decode stopped with error");break;}}
 llama_sampler_free(sampler);
 auto elapsed=std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now()-started).count();
 emit(e,cb,"onLog",std::string(stop_requested.load()?"Generation stopped. ":"Generation finished. ")+"Tokens="+std::to_string(produced)+", elapsed_ms="+std::to_string(elapsed));
 return e->NewStringUTF(out.c_str());
}
extern "C" JNIEXPORT void JNICALL Java_com_zyvora_aihub_NativeEngine_release(JNIEnv*,jobject){std::lock_guard<std::mutex> g(lock_model);if(ctx){llama_free(ctx);ctx=nullptr;}if(model){llama_model_free(model);model=nullptr;}vocab=nullptr;}

extern "C" JNIEXPORT void JNICALL Java_com_zyvora_aihub_NativeEngine_stop(JNIEnv*,jobject){stop_requested.store(true);}
