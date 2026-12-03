package main

/*
#include <stdlib.h>
#include "jni_helpers.h"
*/
import "C"

import (
	"encoding/json"
	"unsafe"

	"douyin/server"
)

//export Java_dev_margbug_mydouyin_core_CoreBridge_nativeStart
func Java_dev_margbug_mydouyin_core_CoreBridge_nativeStart(
	env *C.JNIEnv,
	thiz C.jobject,
	filesDir C.jstring,
	cacheDir C.jstring,
) C.jstring {
	_ = thiz
	cFiles := C.jni_get_utf_chars(env, filesDir)
	defer C.jni_release_utf_chars(env, filesDir, cFiles)
	cCache := C.jni_get_utf_chars(env, cacheDir)
	defer C.jni_release_utf_chars(env, cacheDir, cCache)

	port, token, err := server.Start(C.GoString(cFiles), C.GoString(cCache))
	resp := map[string]any{
		"port":  port,
		"token": token,
	}
	if err != nil {
		resp["error"] = err.Error()
	}
	b, _ := json.Marshal(resp)
	cOut := C.CString(string(b))
	defer C.free(unsafe.Pointer(cOut))
	return C.jni_new_string_utf(env, cOut)
}

//export Java_dev_margbug_mydouyin_core_CoreBridge_nativeStop
func Java_dev_margbug_mydouyin_core_CoreBridge_nativeStop(env *C.JNIEnv, thiz C.jobject) {
	_ = env
	_ = thiz
	server.Stop()
}

func main() {}
