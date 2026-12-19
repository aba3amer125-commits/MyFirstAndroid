package com.feesystem.guard

import androidx.activity.ComponentActivity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class LoginActivity : ComponentActivity() {

    private lateinit var session: SessionManager
    private lateinit var etServer: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var progress: ProgressBar
    private lateinit var tvStatus: TextView

    private var calling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        session = SessionManager(this)
        etServer = findViewById(R.id.etServer)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        progress = findViewById(R.id.progressLogin)
        tvStatus = findViewById(R.id.tvLoginStatus)

        val savedUrl = session.baseUrl
        etServer.setText(
            if (savedUrl.isNotEmpty()) savedUrl else "http://10.0.0.139:8082/fees-system11n/"
        )
        etUsername.setText(session.username)

        if (session.token.isNotEmpty() && session.baseUrl.isNotEmpty()) {
            goToScan()
            return
        }

        btnLogin.setOnClickListener { doLogin() }
    }

    private fun doLogin() {
        if (calling) return

        val server = ApiClient.normalizeBase(etServer.text.toString())
        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()

        if (server.length < 10) {
            setStatus("أدخل عنوان الخادم")
            return
        }
        if (username.isEmpty() || password.isEmpty()) {
            setStatus("أدخل اسم المستخدم وكلمة المرور")
            return
        }

        calling = true
        btnLogin.isEnabled = false
        progress.visibility = View.VISIBLE
        setStatus("جارٍ تسجيل الدخول…")

        val device = (android.os.Build.MODEL ?: "Android").take(90)

        ApiClient.api(server).login(LoginRequest(username, password, device))
            .enqueue(object : Callback<LoginResponse> {
                override fun onResponse(
                    call: Call<LoginResponse>,
                    response: Response<LoginResponse>
                ) {
                    calling = false
                    btnLogin.isEnabled = true
                    progress.visibility = View.GONE

                    val body = response.body()
                    val token = body?.token
                    if (response.isSuccessful && body != null && body.ok && !token.isNullOrEmpty()) {
                        session.baseUrl = server
                        session.username = username
                        session.token = token
                        session.guardName = body.name ?: username
                        etPassword.setText("")
                        goToScan()
                    } else {
                        when {
                            response.code() == 401 || body?.error == "invalid" ->
                                setStatus("اسم المستخدم أو كلمة المرور غير صحيحة")

                            body?.error == "missing" ->
                                setStatus("أدخل اسم المستخدم وكلمة المرور")

                            else ->
                                setStatus("تعذر تسجيل الدخول (${response.code()})")
                        }
                    }
                }

                override fun onFailure(call: Call<LoginResponse>, t: Throwable) {
                    calling = false
                    btnLogin.isEnabled = true
                    progress.visibility = View.GONE
                    setStatus("تعذر الاتصال بالخادم: ${t.message ?: "خطأ في الشبكة"}")
                }
            })
    }

    private fun setStatus(s: String) {
        tvStatus.text = s
    }

    private fun goToScan() {
        startActivity(Intent(this, ScanActivity::class.java))
        finish()
    }
}
