package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONObject

enum class FirestoreOperationType {
  CREATE,
  UPDATE,
  DELETE,
  LIST,
  GET,
  WRITE,
}

object FirestoreErrorHandler {
  private const val TAG = "FirestoreError"

  fun logAndFormat(
    error: Throwable,
    operationType: FirestoreOperationType,
    path: String,
  ): String {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    val payload =
      JSONObject().apply {
        put("error", error.message ?: error.javaClass.simpleName)
        put("operationType", operationType.name.lowercase())
        put("path", path)
        put(
          "authInfo",
          JSONObject().apply {
            put("userId", user?.uid ?: "unauthenticated")
            put("email", user?.email ?: "")
            put("emailVerified", user?.isEmailVerified ?: false)
          },
        )
      }
    Log.e(TAG, payload.toString(), error)
    return when {
      error.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true ->
        "ไม่มีสิทธิ์เข้าถึงข้อมูลนี้ กรุณาตรวจสอบบัญชีที่เข้าสู่ระบบ"
      error.message?.contains("UNAVAILABLE", ignoreCase = true) == true ->
        "ไม่สามารถเชื่อมต่อเซิร์ฟเวอร์ข้อมูลคลาวด์ได้ชั่วคราว"
      else -> error.message ?: "เกิดข้อผิดพลาดในการซิงก์ข้อมูลคลาวด์"
    }
  }
}
