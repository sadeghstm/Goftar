#include <jni.h>
#include <stdint.h>
#include <string.h>
extern void *engine_load(const char*);
extern void engine_free(void*);
extern void *engine_begin(void*,const char*,int);
extern char *engine_feed(void*,const int16_t*,int);
extern void engine_text_free(char*);
extern void engine_end(void*);
#define API(name) JNICALL Java_ir_goftar_voice_Engine_##name
JNIEXPORT jlong API(load)(JNIEnv*e,jclass c,jstring path){
 const char*s=(*e)->GetStringUTFChars(e,path,0);if(!s)return 0;
 void*p=engine_load(s);(*e)->ReleaseStringUTFChars(e,path,s);return (jlong)p;}
JNIEXPORT void API(release)(JNIEnv*e,jclass c,jlong p){engine_free((void*)p);}
JNIEXPORT jlong API(begin)(JNIEnv*e,jclass c,jlong model,jstring lang,jboolean live){
 const char*s=(*e)->GetStringUTFChars(e,lang,0);if(!s)return 0;
 void*p=engine_begin((void*)model,s,live);(*e)->ReleaseStringUTFChars(e,lang,s);return (jlong)p;}
JNIEXPORT jbyteArray API(feed)(JNIEnv*e,jclass c,jlong p,jshortArray a,jint n){
 int16_t buf[1600];if(n>1600||n==0)return NULL;
 if(n>0)(*e)->GetShortArrayRegion(e,a,0,n,buf);
 char*t=engine_feed((void*)p,buf,n);if(!t)return NULL;
 int len=strlen(t);jbyteArray b=(*e)->NewByteArray(e,len);
 if(b)(*e)->SetByteArrayRegion(e,b,0,len,(const jbyte*)t);
 engine_text_free(t);return b;}
JNIEXPORT void API(end)(JNIEnv*e,jclass c,jlong p){engine_end((void*)p);}
