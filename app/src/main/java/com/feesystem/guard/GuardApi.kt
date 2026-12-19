package com.feesystem.guard

import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface GuardApi {

    @POST("api/guard_login.php")
    fun login(@Body body: LoginRequest): Call<LoginResponse>

    @POST("api/guard_check.php")
    fun check(
        @Header("Authorization") auth: String,
        @Body body: CheckRequest
    ): Call<CheckResponse>

    @POST("api/guard_use_exception.php")
    fun useException(
        @Header("Authorization") auth: String,
        @Body body: UseExceptionRequest
    ): Call<SimpleResponse>

    @POST("api/guard_logout.php")
    fun logout(@Header("Authorization") auth: String): Call<SimpleResponse>
}
