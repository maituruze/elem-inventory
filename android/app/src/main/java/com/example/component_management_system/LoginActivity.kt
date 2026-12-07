package com.example.component_management_system

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.example.component_management_system.data.ApiClient
import com.example.component_management_system.data.SessionStore
import com.example.component_management_system.databinding.ActivityLoginBinding
import com.example.component_management_system.databinding.DialogResetBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        val mode = if (SessionStore.isLightTheme(this)) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
        Lang.init(this)
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        Lang.apply(binding.root)
        binding.btnLangToggle.setOnClickListener {
            Lang.toggle(this)
            recreate()
        }
        binding.btnLangToggle.text = if (Lang.isEnglish) "中" else "EN"
        updateServerLabel()
        binding.txtServer.setOnClickListener { showServerDialog() }

        if (SessionStore.isLoggedIn(this)) {
            openMain()
            return
        }

        binding.btnTabLogin.setOnClickListener { switchMode(false) }
        binding.btnTabRegister.setOnClickListener { switchMode(true) }
        binding.btnLogin.setOnClickListener { login() }
        binding.btnRegister.setOnClickListener { register() }
        binding.btnSendCode.setOnClickListener {
            requestCode(binding.inputRegEmail.text?.toString().orEmpty().trim(), binding.btnSendCode, "register")
        }
        binding.linkForgot.setOnClickListener { showResetDialog() }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun switchMode(showRegister: Boolean) {
        binding.loginBox.visibility = if (showRegister) android.view.View.GONE else android.view.View.VISIBLE
        binding.registerBox.visibility = if (showRegister) android.view.View.VISIBLE else android.view.View.GONE
        binding.btnTabLogin.setBackgroundResource(if (showRegister) R.drawable.bg_tab_normal else R.drawable.bg_tab_selected)
        binding.btnTabRegister.setBackgroundResource(if (showRegister) R.drawable.bg_tab_selected else R.drawable.bg_tab_normal)
        val accent = getColor(R.color.elem_accent)
        val muted = getColor(R.color.elem_muted)
        binding.btnTabLogin.setTextColor(if (showRegister) muted else accent)
        binding.btnTabRegister.setTextColor(if (showRegister) accent else muted)
        binding.btnTabLogin.setTypeface(null, if (showRegister) android.graphics.Typeface.NORMAL else android.graphics.Typeface.BOLD)
        binding.btnTabRegister.setTypeface(null, if (showRegister) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        showError("")
    }

    private fun login() {
        val baseUrl = SessionStore.baseUrl(this)
        val account = binding.inputUser.text?.toString()?.trim().orEmpty()
        val password = binding.inputPass.text?.toString().orEmpty()

        when {
            account.isBlank() -> return showError("请输入邮箱或用户名")
            password.isBlank() -> return showError("请输入密码")
        }

        setLoading(true)
        showError("")
        executor.execute {
            try {
                val data = ApiClient.login(baseUrl, account, password)
                val token = data.optString("token")
                val userJson = data.optJSONObject("user")?.toString() ?: "{}"
                if (token.isBlank()) {
                    throw IllegalStateException("服务器未返回登录凭证")
                }
                SessionStore.save(this, token, userJson, baseUrl)
                runOnUiThread { openMain() }
            } catch (e: Exception) {
                runOnUiThread {
                    showError(e.message ?: "登录失败")
                    setLoading(false)
                }
            }
        }
    }

    private fun register() {
        val baseUrl = SessionStore.baseUrl(this)
        val email = binding.inputRegEmail.text?.toString()?.trim().orEmpty()
        val code = binding.inputRegCode.text?.toString()?.trim().orEmpty()
        val password = binding.inputRegPass.text?.toString().orEmpty()
        val confirm = binding.inputRegPass2.text?.toString().orEmpty()
        val displayName = binding.inputRegName.text?.toString()?.trim().orEmpty()

        when {
            !isEmail(email) -> return showError("请输入正确的邮箱地址")
            code.isBlank() -> return showError("请输入邮箱验证码")
            displayName.isBlank() -> return showError("请输入昵称")
            password.length < 6 -> return showError("密码至少 6 位")
            password != confirm -> return showError("两次输入的密码不一致")
        }

        showError("")
        binding.btnRegister.isEnabled = false
        binding.btnRegister.text = "注册中…"
        executor.execute {
            try {
                val data = ApiClient.register(baseUrl, email, code, password, displayName)
                val needApproval = data.optBoolean("needApproval", true)
                if (needApproval) {
                    runOnUiThread {
                        resetRegisterButtons()
                        toast("注册成功，等待管理员审批后即可登录")
                        binding.inputUser.setText(email)
                        switchMode(false)
                    }
                } else {
                    val loginData = ApiClient.login(baseUrl, email, password)
                    val token = loginData.optString("token")
                    val userJson = loginData.optJSONObject("user")?.toString() ?: "{}"
                    SessionStore.save(this, token, userJson, baseUrl)
                    runOnUiThread {
                        resetRegisterButtons()
                        toast("注册成功，已自动登录")
                        openMain()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    resetRegisterButtons()
                    showError(e.message ?: "注册失败")
                }
            }
        }
    }

    private fun updateServerLabel() {
        binding.txtServer.text = "服务器：${SessionStore.baseUrl(this)}"
        Lang.apply(binding.txtServer)
    }

    /** 登录页允许切换后端地址，方便使用他人分享的 APK 连接自己的服务器。 */
    private fun showServerDialog() {
        val density = resources.displayMetrics.density
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), 0)
        }
        val tip = android.widget.TextView(this).apply {
            text = Lang.tr("填写后端地址，需包含 /api/，例如 https://example.com/api/") ?: ""
            textSize = 12f
            setTextColor(getColor(R.color.elem_muted))
        }
        val input = android.widget.EditText(this).apply {
            setText(SessionStore.baseUrl(this@LoginActivity))
            hint = Lang.tr("如 https://example.com/api/")
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        container.addView(tip)
        container.addView(input)

        MaterialAlertDialogBuilder(this)
            .setTitle(Lang.tr("服务器地址"))
            .setView(container)
            .setNegativeButton(Lang.tr("取消"), null)
            .setPositiveButton(Lang.tr("保存")) { _, _ ->
                val raw = input.text?.toString().orEmpty().trim()
                if (raw.isBlank()) return@setPositiveButton
                SessionStore.setBaseUrl(this, raw)
                updateServerLabel()
                toast(Lang.tr("服务器地址已保存，请重新登录") ?: "")
            }
            .show()
    }

    private fun showResetDialog() {
        val dialogBinding = DialogResetBinding.inflate(layoutInflater)
        val typed = binding.inputUser.text?.toString()?.trim().orEmpty()
        if (isEmail(typed)) dialogBinding.resetEmail.setText(typed)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("邮箱找回密码")
            .setView(dialogBinding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("重置密码", null)
            .create()

        dialog.setOnShowListener {
            dialogBinding.btnSendResetCode.setOnClickListener {
                requestCode(
                    dialogBinding.resetEmail.text?.toString().orEmpty().trim(),
                    dialogBinding.btnSendResetCode,
                    "reset",
                )
            }
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val baseUrl = SessionStore.baseUrl(this)
                val email = dialogBinding.resetEmail.text?.toString()?.trim().orEmpty()
                val code = dialogBinding.resetCode.text?.toString()?.trim().orEmpty()
                val newPassword = dialogBinding.resetPass.text?.toString().orEmpty()
                when {
                    !isEmail(email) -> return@setOnClickListener toast("请输入正确的邮箱地址")
                    code.isBlank() -> return@setOnClickListener toast("请输入邮箱验证码")
                    newPassword.length < 6 -> return@setOnClickListener toast("新密码至少 6 位")
                }
                executor.execute {
                    try {
                        val message = ApiClient.resetPassword(baseUrl, email, code, newPassword)
                        runOnUiThread {
                            dialog.dismiss()
                            toast(message)
                            binding.inputUser.setText(email)
                        }
                    } catch (e: Exception) {
                        runOnUiThread { toast(e.message ?: "重置失败") }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun requestCode(email: String, button: Button, purpose: String) {
        val baseUrl = SessionStore.baseUrl(this)
        if (!isEmail(email)) return showError("请输入正确的邮箱地址")

        val original = if (purpose == "register") "发送验证码" else "发送验证码"
        button.isEnabled = false
        button.text = "发送中…"
        executor.execute {
            try {
                val message = ApiClient.sendCode(baseUrl, email, purpose)
                runOnUiThread {
                    toast(message)
                    startCountdown(button, original)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    button.isEnabled = true
                    button.text = original
                    (e.message ?: "验证码发送失败").let { msg ->
                        showError(msg)
                        toast(msg)
                    }
                }
            }
        }
    }

    private fun startCountdown(button: Button, original: String) {
        var left = 60
        val runnable = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                left -= 1
                if (left <= 0) {
                    button.isEnabled = true
                    button.text = original
                } else {
                    button.text = "${left}s 后重发"
                    button.postDelayed(this, 1000)
                }
            }
        }
        button.text = "${left}s 后重发"
        button.postDelayed(runnable, 1000)
    }

    private fun resetRegisterButtons() {
        binding.btnRegister.isEnabled = true
        binding.btnRegister.text = "注册账号"
    }

    private fun isEmail(value: String): Boolean =
        Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$").matches(value)

    private fun setLoading(loading: Boolean) {
        binding.btnLogin.isEnabled = !loading
        binding.btnLogin.text = if (loading) "登录中…" else "登 录"
    }

    private fun showError(message: String) {
        binding.txtError.text = message
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
