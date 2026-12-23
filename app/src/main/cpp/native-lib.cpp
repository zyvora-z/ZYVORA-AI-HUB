#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include "llama.h"
static llama_model *model=nullptr;
static llama_context *ctx=nullptr;
static const llama_vocab *vocab=nullptr;
static std::mutex lock_model;
extern "C" JNIEXPORT jboolean JNICALL Java_com_zyvora_aihub_NativeEngine_loadModel(JNIEnv* e,jobject,jstring path,jint nctx) {
 std::lock_guard<std::mutex> l(lock_model);
 if(ctx){llama_free(ctx);ctx=nullptr;} if(model){llama_model_free(model);model=nullptr;}
 const char* p=e->GetStringUTFChars(path,nullptr);
 auto mp=llama_model_default_params(); model=llama_model_load_from_file(p,mp); e->ReleaseStringUTFChars(path,p);
 if(!model)return JNI_FALSE;
 auto cp=llama_context_default_params(); cp.n_ctx=(uint32_t)nctx; ctx=llama_init_from_model(model,cp);
 if(!ctx){llama_model_free(model);model=nullptr;return JNI_FALSE;}
 vocab=llama_model_get_vocab(model); return JNI_TRUE;
}
extern "C" JNIEXPORT jstring JNICALL Java_com_zyvora_aihub_NativeEngine_generate(JNIEnv* e,jobject,jstring text,jint limit) {
 std::lock_guard<std::mutex> l(lock_model); if(!ctx||!vocab)return e->NewStringUTF("No model loaded");
 const char* s=e->GetStringUTFChars(text,nullptr); std::string prompt(s); e->ReleaseStringUTFChars(text,s);
 int n=-llama_tokenize(vocab,prompt.c_str(),(int32_t)prompt.size(),nullptr,0,true,true);
 if(n<=0)return e->NewStringUTF("Tokenization failed");
 std::vector<llama_token> toks(n);
 if(llama_tokenize(vocab,prompt.c_str(),(int32_t)prompt.size(),toks.data(),n,true,true)<0)return e->NewStringUTF("Tokenization failed");
 llama_memory_clear(llama_get_memory(ctx),true);
 auto batch=llama_batch_get_one(toks.data(),(int32_t)toks.size());
 if(llama_decode(ctx,batch)!=0)return e->NewStringUTF("Prompt evaluation failed");
 auto sampler=llama_sampler_chain_init(llama_sampler_chain_default_params());
 llama_sampler_chain_add(sampler,llama_sampler_init_greedy());
 std::string out; char piece[256];
 for(int i=0;i<limit;i++){
  auto token=llama_sampler_sample(sampler,ctx,-1); if(llama_vocab_is_eog(vocab,token))break;
  int k=llama_token_to_piece(vocab,token,piece,sizeof(piece),0,true); if(k>0)out.append(piece,k);
  auto next=token; auto b=llama_batch_get_one(&next,1); if(llama_decode(ctx,b)!=0)break;
 }
 llama_sampler_free(sampler); return e->NewStringUTF(out.c_str());
}
extern "C" JNIEXPORT void JNICALL Java_com_zyvora_aihub_NativeEngine_release(JNIEnv*,jobject) {
 std::lock_guard<std::mutex> l(lock_model); if(ctx){llama_free(ctx);ctx=nullptr;} if(model){llama_model_free(model);model=nullptr;} vocab=nullptr;
}
