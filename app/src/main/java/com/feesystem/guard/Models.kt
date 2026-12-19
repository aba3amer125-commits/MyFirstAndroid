package com.feesystem.guard

import com.google.gson.annotations.SerializedName

data class LoginRequest(
    val username: String,
    val password: String,
    val device: String
)

data class LoginResponse(
    val ok: Boolean = false,
    val token: String? = null,
    val name: String? = null,
    val error: String? = null
)

data class CheckRequest(
    val qrtext: String? = null,
    @SerializedName("student_id") val studentId: String? = null
)

data class CheckResponse(
    val ok: Boolean = false,
    val verdict: String? = null,
    val name: String? = null,
    val id: String? = null,
    @SerializedName("exception_id") val exceptionId: Int? = null,
    val error: String? = null
)

data class UseExceptionRequest(
    @SerializedName("exception_id") val exceptionId: Int
)

data class SimpleResponse(
    val ok: Boolean = false,
    val used: Boolean = false,
    val error: String? = null
)
