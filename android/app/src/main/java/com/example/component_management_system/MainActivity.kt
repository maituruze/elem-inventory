package com.example.component_management_system

import android.app.ProgressDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.component_management_system.data.ApiClient
import com.example.component_management_system.data.AiCodeItem
import com.example.component_management_system.data.ApkVersionItem
import com.example.component_management_system.data.BatchItem
import com.example.component_management_system.data.BinDetail
import com.example.component_management_system.data.BinItem
import com.example.component_management_system.data.BomCompareResult
import com.example.component_management_system.data.PartItem
import com.example.component_management_system.data.SessionStore
import com.example.component_management_system.data.StatsData
import com.example.component_management_system.data.SupplierItem
import com.example.component_management_system.data.UserItem
import com.example.component_management_system.databinding.ActivityMainBinding
import com.example.component_management_system.databinding.DialogAdjustBinding
import com.example.component_management_system.databinding.DialogBinDetailBinding
import com.example.component_management_system.databinding.DialogChangePasswordBinding
import com.example.component_management_system.databinding.DialogPartEditBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var invAdapter: PartAdapter
    private lateinit var alertAdapter: PartAdapter
    private lateinit var binAdapter: BinAdapter
    private lateinit var supplierAdapter: SupplierAdapter
    private lateinit var txAdapter: TransactionAdapter
    private lateinit var bomAdapter: CompareAdapter
    private val executor = Executors.newSingleThreadExecutor()

    private var currentView = "dashboard"
    private var currentCode = ""
    private var txUserFilter = ""
    private var lastBackAt = 0L
    private var allBins: List<BinItem> = emptyList()
    private var allSuppliers: List<SupplierItem> = emptyList()
    private var binDialog: AlertDialog? = null
    private var bomBatches: List<BatchItem> = emptyList()
    private var purchaseBatches: List<BatchItem> = emptyList()
    private var selectedBomBatchId: Int? = null
    private var selectedPurchaseBatchId: Int? = null
    private var fillingBatches = false

    private val titles = mapOf(
        "dashboard" to "仪表盘",
        "inventory" to "元器件库",
        "boxes" to "料盒布局",
        "alerts" to "库存预警",
        "bom" to "BOM 管理",
        "suppliers" to "供应商管理",
        "transactions" to "出入库记录",
        "settings" to "设置与权限",
    )

    private val scanLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim().orEmpty()
        if (raw.isNotBlank()) {
            val code = extractBinCode(raw)
            binding.inputBin.setText(code)
            lookupBin(code)
        }
    }

    private val importCsvLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) chooseImportMode(uri)
    }

    private val materialLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) chooseMaterialType(uri)
    }

    private val apkPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) promptApkUpload(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applySavedTheme()
        Lang.init(this)
        super.onCreate(savedInstanceState)
        if (!SessionStore.isLoggedIn(this)) {
            goLogin()
            return
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupDrawer()
        setupAdapters()
        setupActions()
        setupBackPress()
        populateUser()
        switchView(savedInstanceState?.getString("currentView") ?: "dashboard")
        Lang.apply(binding.root)
        binding.btnLangToggle.text = if (Lang.isEnglish) "中" else "EN"
        binding.root.postDelayed({ checkAppUpdate(false) }, 1500)
    }

    /** 按本地偏好应用深色 / 亮色主题（默认深色）。 */
    private fun applySavedTheme() {
        val mode = if (SessionStore.isLightTheme(this)) {
            AppCompatDelegate.MODE_NIGHT_NO
        } else {
            AppCompatDelegate.MODE_NIGHT_YES
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("currentView", currentView)
    }

    private fun toggleTheme() {
        val light = !SessionStore.isLightTheme(this)
        SessionStore.setLightTheme(this, light)
        AppCompatDelegate.setDefaultNightMode(
            if (light) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
        )
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.drawerLayout.closeDrawers()
                    return
                }
                if (currentView != "dashboard") {
                    switchView("dashboard")
                    return
                }
                val now = System.currentTimeMillis()
                if (now - lastBackAt < 2000) {
                    finish()
                } else {
                    lastBackAt = now
                    toast("再按一次退出应用")
                }
            }
        })
    }

    override fun onDestroy() {
        binDialog?.dismiss()
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun setupDrawer() {
        binding.btnMenu.setOnClickListener {
            binding.drawerLayout.openDrawer(GravityCompat.START)
        }
        binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
        binding.navDashboard.setOnClickListener { switchView("dashboard") }
        binding.navInventory.setOnClickListener { switchView("inventory") }
        binding.navBoxes.setOnClickListener { switchView("boxes") }
        binding.navAlerts.setOnClickListener { switchView("alerts") }
        binding.navBom.setOnClickListener { switchView("bom") }
        binding.navSuppliers.setOnClickListener { switchView("suppliers") }
        binding.navTransactions.setOnClickListener { switchView("transactions") }
        binding.navSettings.setOnClickListener { switchView("settings") }
        binding.btnDrawerLogout.setOnClickListener { confirmLogout() }
        binding.btnDashAlertsAll.setOnClickListener { switchView("alerts") }
    }

    private fun setupAdapters() {
        val isAdmin = SessionStore.isAdmin(this)
        invAdapter = PartAdapter(
            showEdit = isAdmin,
            onEdit = { part -> showPartDialog(part) },
            onCustomAdjust = { part -> showAdjustDialog(part) },
        )
        alertAdapter = PartAdapter(
            showEdit = isAdmin,
            onEdit = { part -> showPartDialog(part) },
            onCustomAdjust = { part -> showAdjustDialog(part) },
        )
        binAdapter = BinAdapter { bin -> lookupBin(bin.code) }
        supplierAdapter = SupplierAdapter { supplier -> showSupplierActions(supplier) }
        txAdapter = TransactionAdapter()
        bomAdapter = CompareAdapter()

        binding.invList.layoutManager = LinearLayoutManager(this)
        binding.invList.adapter = invAdapter
        binding.alertList.layoutManager = LinearLayoutManager(this)
        binding.alertList.adapter = alertAdapter
        binding.boxList.layoutManager = LinearLayoutManager(this)
        binding.boxList.adapter = binAdapter
        binding.supplierList.layoutManager = LinearLayoutManager(this)
        binding.supplierList.adapter = supplierAdapter
        binding.txList.layoutManager = LinearLayoutManager(this)
        binding.txList.adapter = txAdapter
        binding.bomList.layoutManager = LinearLayoutManager(this)
        binding.bomList.adapter = bomAdapter
    }

    private fun setupActions() {
        binding.btnScan.setOnClickListener { startScan() }
        binding.btnScanFloat.setOnClickListener { startScan() }
        binding.btnLookup.setOnClickListener { lookupBin(binding.inputBin.text?.toString().orEmpty()) }
        binding.inputBin.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                lookupBin(binding.inputBin.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
        binding.btnInvSearch.setOnClickListener { loadInventory() }
        if (SessionStore.isAdmin(this)) {
            binding.btnInvManage.visibility = View.VISIBLE
            binding.btnInvManage.setOnClickListener { showInventoryManageMenu() }
        }
        binding.invSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                loadInventory()
                true
            } else {
                false
            }
        }
        binding.btnBoxRefresh.setOnClickListener { loadBoxes() }
        binding.btnBinImport.setOnClickListener { showAddBinDialog() }
        binding.btnBinAssign.setOnClickListener { showBinAssignDialog() }
        binding.btnBinRemove.setOnClickListener { showBinRemoveDialog() }
        binding.btnSupplierRefresh.setOnClickListener { loadSuppliers() }
        binding.btnSupplierAdd.setOnClickListener { showSupplierForm(null) }
        binding.inputSupplierSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filterSuppliers()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        binding.inputBinSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filterBins()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        binding.btnTxRefresh.setOnClickListener { loadTransactions() }
        binding.btnTxFilter.setOnClickListener { showTxUserFilter() }
        binding.tileTypes.setOnClickListener { switchView("inventory") }
        binding.tileStock.setOnClickListener { switchView("inventory") }
        binding.tileWarn.setOnClickListener { switchView("boxes") }
        binding.tileBad.setOnClickListener { switchView("alerts") }
        binding.btnBomRefresh.setOnClickListener {
            if (selectedBomBatchId == null) toast("请先选择 BOM 文件") else loadBomCompare()
        }
        binding.btnBomImport.setOnClickListener { materialLauncher.launch("*/*") }
        binding.btnBomBatches.setOnClickListener { showBatchManager() }
        binding.btnBomDeduct.setOnClickListener { confirmDeduct() }
        binding.btnPurchaseManage.setOnClickListener { showPurchasePreview() }
        binding.spinnerBomBatch.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (fillingBatches) return
                val next = bomBatches.getOrNull(position - 1)?.id
                val changed = next != selectedBomBatchId
                selectedBomBatchId = next
                if (next != null) clearOtherBatch("bom")
                updateBomActions()
                if (changed && currentView == "bom") {
                    if (next == null) {
                        clearBomResult()
                    } else {
                        loadBomCompare()
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.spinnerPurchaseBatch.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (fillingBatches) return
                val next = purchaseBatches.getOrNull(position - 1)?.id
                selectedPurchaseBatchId = next
                if (next != null) clearOtherBatch("purchase")
                updateBomActions()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.btnChangePassword.setOnClickListener { showChangePasswordDialog() }
        binding.btnChangeEmail.setOnClickListener { showChangeEmailDialog() }
        binding.btnManageAiCodes.setOnClickListener { showAiCodeManager() }
        binding.btnThemeToggle.setOnClickListener { toggleTheme() }
        binding.btnLangToggle.setOnClickListener {
            Lang.toggle(this)
            recreate()
        }
        binding.btnLogoutSettings.setOnClickListener { confirmLogout() }
        binding.btnCheckUpdate.setOnClickListener { checkAppUpdate(true) }
        binding.btnManageApk.setOnClickListener { showApkVersionManager() }
    }

    private fun populateUser() {
        val name = SessionStore.displayName(this).ifBlank { SessionStore.username(this) }
        val role = if (SessionStore.isAdmin(this)) "管理员" else "普通用户"
        binding.txtUser.text = "$name · $role"
        binding.txtDrawerUser.text = name
        binding.txtDrawerRole.text = role
        binding.txtDrawerAvatar.text = name.take(1).ifBlank { "系" }

        binding.txtSetName.text = name
        binding.txtSetAccount.text =
            "用户名：${SessionStore.username(this)} ｜ 邮箱：${SessionStore.email(this).ifBlank { "未绑定" }}"
        binding.txtSetRole.text = "角色：$role ｜ 状态：${statusLabel(SessionStore.status(this))}"
        binding.txtSetServer.text = "服务器：${SessionStore.baseUrl(this)}"
        binding.txtAppVersion.text = "当前版本 v${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）"
        binding.adminSection.visibility = if (SessionStore.isAdmin(this)) View.VISIBLE else View.GONE
        binding.btnManageApk.visibility = if (SessionStore.isAdmin(this)) View.VISIBLE else View.GONE
        binding.btnSupplierAdd.visibility = View.VISIBLE
        binding.btnThemeToggle.text = if (SessionStore.isLightTheme(this)) "☀" else "🌙"
    }

    // ---------------- App 在线升级 ----------------

    private fun checkAppUpdate(manual: Boolean) {
        runAsync({ ApiClient.appLatest(this) }) { item ->
            if (item == null || !isNewerRemoteVersion(item)) {
                if (manual) toast("已是最新版本 v${BuildConfig.VERSION_NAME}")
                return@runAsync
            }
            showUpdateDialog(item)
        }
    }

    /** 优先按版本文本比较（1.3 与 1.3 视为相同），无法解析时再比较 versionCode。 */
    private fun isNewerRemoteVersion(item: ApkVersionItem): Boolean {
        val local = parseVersionParts(BuildConfig.VERSION_NAME)
        val remote = parseVersionParts(item.versionName)
        if (local != null && remote != null) {
            val size = maxOf(local.size, remote.size)
            for (index in 0 until size) {
                val left = local.getOrElse(index) { 0 }
                val right = remote.getOrElse(index) { 0 }
                if (right != left) return right > left
            }
            return false
        }
        return item.versionCode > BuildConfig.VERSION_CODE
    }

    private fun parseVersionParts(raw: String): List<Int>? {
        val parts = Regex("\\d+")
            .findAll(raw)
            .map { it.value.toIntOrNull() ?: 0 }
            .toList()
        return parts.ifEmpty { null }
    }

    private fun showUpdateDialog(item: ApkVersionItem) {
        val message = buildString {
            append("发现新版本 v${item.versionName}（当前 v${BuildConfig.VERSION_NAME}）")
            if (item.changelog.isNotBlank()) append("\n\n").append(item.changelog)
            if (item.force) append("\n\n该版本为强制更新")
        }
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("应用更新")
            .setMessage(message)
            .setPositiveButton("立即更新") { _, _ -> downloadAndInstall(item) }
        if (!item.force) builder.setNegativeButton("稍后", null)
        builder.setCancelable(!item.force).show()
    }

    private fun downloadAndInstall(item: ApkVersionItem) {
        val dialog = ProgressDialog(this).apply {
            setTitle("正在下载更新")
            setMessage("v${item.versionName}")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setCancelable(false)
            show()
        }
        executor.execute {
            try {
                val bytes = ApiClient.downloadApk(this, item.downloadPath) { percent ->
                    runOnUiThread { dialog.progress = percent }
                }
                val file = File(cacheDir, "elem-update-${item.versionName}.apk")
                file.writeBytes(bytes)
                runOnUiThread {
                    dialog.dismiss()
                    installApk(file)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    dialog.dismiss()
                    handleError(e)
                }
            }
        }
    }

    private fun installApk(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("无法启动安装程序，请检查系统是否允许安装未知来源应用")
        }
    }

    private fun showApkVersionManager() {
        runAsync({ ApiClient.appVersions(this) }) { items ->
            if (items.isEmpty()) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("APK 版本管理")
                    .setMessage("暂无已上传版本，是否现在上传？")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("上传 APK") { _, _ -> apkPickerLauncher.launch("*/*") }
                    .show()
                return@runAsync
            }
            val labels = items.map {
                "v${it.versionName}${if (it.active) "（当前）" else ""} · ${it.createdAt}"
            }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("APK 版本管理")
                .setItems(labels) { _, which -> showApkVersionActions(items[which]) }
                .setNegativeButton("关闭", null)
                .setNeutralButton("上传新版本") { _, _ -> apkPickerLauncher.launch("*/*") }
                .show()
        }
    }

    private fun showApkVersionActions(item: ApkVersionItem) {
        if (item.active) {
            toast("v${item.versionName} 已是当前激活版本")
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("v${item.versionName}")
            .setItems(arrayOf("激活该版本", "删除该版本")) { _, which ->
                if (which == 0) {
                    runAsync({ ApiClient.activateApk(this, item.id) }) {
                        toast("已激活 v${item.versionName}")
                        showApkVersionManager()
                    }
                } else {
                    runAsync({ ApiClient.deleteApk(this, item.id) }) {
                        toast("已删除 v${item.versionName}")
                        showApkVersionManager()
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun promptApkUpload(uri: Uri) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 0)
        }
        val versionInput = EditText(this).apply {
            hint = "版本号，如 1.3"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val changelogInput = EditText(this).apply {
            hint = "更新说明（可选）"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val forceCheck = CheckBox(this).apply {
            text = "强制更新"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val activateCheck = CheckBox(this).apply {
            text = "上传后立即激活"
            isChecked = true
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        container.addView(versionInput)
        container.addView(changelogInput)
        container.addView(forceCheck)
        container.addView(activateCheck)

        MaterialAlertDialogBuilder(this)
            .setTitle("上传 APK")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("上传") { _, _ ->
                val version = versionInput.text?.toString()?.trim().orEmpty()
                if (version.isBlank()) {
                    toast("请填写版本号")
                    return@setPositiveButton
                }
                runAsync({
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: ByteArray(0)
                    if (bytes.isEmpty()) throw IllegalStateException("APK 文件内容为空")
                    ApiClient.uploadApk(
                        this,
                        bytes,
                        "elem-$version.apk",
                        version,
                        changelogInput.text?.toString()?.trim().orEmpty(),
                        forceCheck.isChecked,
                        activateCheck.isChecked,
                    )
                }) {
                    toast("APK 已上传")
                    showApkVersionManager()
                }
            }
            .show()
    }

    private fun switchView(view: String) {
        currentView = view
        val views = mapOf(
            "dashboard" to binding.viewDashboard,
            "inventory" to binding.viewInventory,
            "boxes" to binding.viewBoxes,
            "alerts" to binding.viewAlerts,
            "bom" to binding.viewBom,
            "suppliers" to binding.viewSuppliers,
            "transactions" to binding.viewTransactions,
            "settings" to binding.viewSettings,
        )
        views.forEach { (key, target) ->
            target.visibility = if (key == view) View.VISIBLE else View.GONE
        }
        binding.txtPageTitle.text = titles[view] ?: "ELEM·库"
        binding.btnScanFloat.visibility = if (view == "settings") View.GONE else View.VISIBLE
        binding.drawerLayout.closeDrawers()
        highlightNav(view)
        when (view) {
            "dashboard" -> refreshStats()
            "inventory" -> loadInventory()
            "boxes" -> loadBoxes()
            "alerts" -> loadAlerts()
            "bom" -> loadBatches()
            "suppliers" -> loadSuppliers()
            "transactions" -> loadTransactions()
            "settings" -> {
                populateUser()
                if (SessionStore.isAdmin(this)) loadUsers()
            }
        }
        Lang.apply(binding.root)
    }

    private fun highlightNav(view: String) {
        val navs = mapOf(
            "dashboard" to binding.navDashboard,
            "inventory" to binding.navInventory,
            "boxes" to binding.navBoxes,
            "alerts" to binding.navAlerts,
            "bom" to binding.navBom,
            "suppliers" to binding.navSuppliers,
            "transactions" to binding.navTransactions,
            "settings" to binding.navSettings,
        )
        navs.forEach { (key, row) ->
            val active = key == view
            row.setBackgroundResource(if (active) R.drawable.bg_tab_selected else R.drawable.bg_tab_normal)
            val color = ContextCompat.getColor(this, if (active) R.color.elem_accent else R.color.elem_muted)
            for (index in 0 until row.childCount) {
                val child = row.getChildAt(index)
                if (child is TextView && child.id != R.id.navTotal && child.id != R.id.navBox && child.id != R.id.navAlert) {
                    child.setTextColor(color)
                }
            }
        }
    }

    // ---------------- 数据加载 ----------------

    private fun <T> runAsync(block: () -> T, onSuccess: (T) -> Unit) {
        binding.progress.visibility = View.VISIBLE
        executor.execute {
            try {
                val result = block()
                runOnUiThread {
                    binding.progress.visibility = View.GONE
                    onSuccess(result)
                    Lang.apply(binding.root)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    binding.progress.visibility = View.GONE
                    handleError(e)
                }
            }
        }
    }

    private fun refreshStats() {
        runAsync({ ApiClient.stats(this) }) { stats ->
            renderStats(stats)
        }
    }

    private fun renderStats(stats: StatsData) {
        binding.txtStatTypes.text = "${stats.types}"
        binding.txtStatStock.text = "${stats.stock}"
        binding.txtStatWarn.text = "${stats.bins}"
        binding.txtStatBad.text = "${stats.bad}"
        binding.navTotal.text = "${stats.types}"
        binding.navBox.text = "${stats.bins}"
        binding.navAlert.text = "${stats.warn + stats.bad}"
        renderDashboardAlerts(stats)
        renderDashboardBins(stats.binItems)
    }

    private fun renderDashboardAlerts(stats: StatsData) {
        val container = binding.dashAlertList
        container.removeAllViews()
        if (stats.alerts.isEmpty()) {
            container.addView(detailText("✅ 库存健康，暂无预警", R.color.elem_good))
            return
        }
        stats.alerts.take(6).forEach { part ->
            val color = when (part.status) {
                "bad" -> R.color.elem_bad
                "warn" -> R.color.elem_warn
                else -> R.color.elem_good
            }
            val text = when (part.status) {
                "bad" -> "缺货"
                "warn" -> "低库存"
                else -> "正常"
            }
            val row = detailText(
                "$text · ${part.comment} · 在库 ${part.stock}",
                color,
            )
            row.setOnClickListener { switchView("alerts") }
            container.addView(row)
        }
    }

    private fun renderDashboardBins(bins: List<BinItem>) {
        val container = binding.dashBinRow
        container.removeAllViews()
        if (bins.isEmpty()) {
            container.addView(detailText("尚未设置料盒库位", R.color.elem_dim))
            return
        }
        bins.forEach { bin ->
            val color = when (bin.health) {
                "bad" -> R.color.elem_bad
                "warn" -> R.color.elem_warn
                "blank" -> R.color.elem_dim
                else -> R.color.elem_good
            }
            val chip = TextView(this).apply {
                text = "${bin.code}\n${bin.count} 种"
                setTextColor(ContextCompat.getColor(this@MainActivity, color))
                textSize = 11f
                gravity = android.view.Gravity.CENTER
                setBackgroundResource(R.drawable.bg_stat_tile)
                setPadding(18, 12, 18, 12)
                setOnClickListener { lookupBin(bin.code) }
            }
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            params.marginEnd = 8
            container.addView(chip, params)
        }
    }

    private fun loadInventory() {
        val query = binding.invSearch.text?.toString()?.trim().orEmpty()
        runAsync({ ApiClient.parts(this, query = query) }) { items ->
            invAdapter.submit(items)
            binding.txtInvCount.text = "共 ${items.size} 条"
            binding.invEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun loadBoxes() {
        runAsync({ ApiClient.bins(this) }) { bins ->
            allBins = bins
            filterBins()
            binding.navBox.text = "${bins.size}"
        }
    }

    private fun filterBins() {
        val q = binding.inputBinSearch.text?.toString()?.trim().orEmpty().lowercase()
        val rows = allBins.filter { bin ->
            q.isBlank() || listOf(bin.code, bin.name).joinToString(" ").lowercase().contains(q)
        }
        binAdapter.submit(rows)
        binding.boxEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        binding.boxEmpty.text = if (allBins.isEmpty()) "暂无料盒" else "没有匹配的料盒"
    }

    private fun loadAlerts() {
        runAsync({ ApiClient.parts(this) }) { items ->
            val alerts = items
                .filter { it.status != "good" }
                .sortedWith(compareBy({ it.status != "bad" }, { it.stock }))
            alertAdapter.submit(alerts)
            binding.txtAlertCount.text = "共 ${alerts.size} 项需要处理"
            binding.alertEmpty.visibility = if (alerts.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun loadBomCompare() {
        val boards = binding.inputBomBoards.text?.toString()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        binding.inputBomBoards.setText(boards.toString())
        runAsync({ ApiClient.compareBomStock(this, boards, selectedBomBatchId) }) { result ->
            renderBomChips(result)
            binding.txtBomSummary.text =
                "×$boards 板" + if (result.source.isNotBlank()) " · ${result.source}" else ""
            bomAdapter.submit(result.items)
            binding.bomEmpty.text = "暂无对比数据"
            binding.bomEmpty.visibility = if (result.items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    // ---------------- BOM 批次 / 导入 / 扣库 ----------------

    private fun loadBatches() {
        runAsync({ ApiClient.materialBatches(this) }) { items ->
            bomBatches = items.filter { it.kind == "bom" }
            purchaseBatches = items.filter { it.kind == "purchase" }
            if (selectedBomBatchId != null && bomBatches.none { it.id == selectedBomBatchId }) {
                selectedBomBatchId = null
            }
            if (selectedPurchaseBatchId != null && purchaseBatches.none { it.id == selectedPurchaseBatchId }) {
                selectedPurchaseBatchId = null
            }
            if (selectedBomBatchId != null && selectedPurchaseBatchId != null) {
                selectedPurchaseBatchId = null
            }
            fillingBatches = true
            fillBatchSpinner(binding.spinnerBomBatch, bomBatches, selectedBomBatchId)
            fillBatchSpinner(binding.spinnerPurchaseBatch, purchaseBatches, selectedPurchaseBatchId)
            fillingBatches = false
            updateBomActions()
            if (selectedBomBatchId != null) {
                loadBomCompare()
            } else {
                clearBomResult()
            }
        }
    }

    private fun updateBomActions() {
        val hasBom = selectedBomBatchId != null
        val hasPurchase = selectedPurchaseBatchId != null
        binding.btnBomDeduct.visibility = if (hasBom) View.VISIBLE else View.GONE
        binding.btnPurchaseManage.visibility = if (hasPurchase) View.VISIBLE else View.GONE
    }

    /** PCB BOM 与采购表只能选用一个，选了新的就清空另一个。 */
    private fun clearOtherBatch(kind: String) {
        fillingBatches = true
        if (kind == "bom") {
            selectedPurchaseBatchId = null
            fillBatchSpinner(binding.spinnerPurchaseBatch, purchaseBatches, null)
        } else {
            selectedBomBatchId = null
            fillBatchSpinner(binding.spinnerBomBatch, bomBatches, null)
        }
        fillingBatches = false
    }

    private fun clearBomResult() {
        binding.bomChipRow.removeAllViews()
        binding.txtBomSummary.text =
            if (bomBatches.isEmpty()) "暂无 BOM，请先点击导入" else "请选择 BOM 文件后对比或扣库"
        bomAdapter.submit(emptyList())
        binding.bomEmpty.visibility = View.VISIBLE
        binding.bomEmpty.text = "尚未选择 BOM 文件"
    }

    private fun renderBomChips(result: BomCompareResult) {
        val row = binding.bomChipRow
        row.removeAllViews()
        row.addView(makeChip(result.total, "总计", R.color.elem_muted))
        row.addView(makeChip(result.needBuy, "需采购", R.color.elem_bad))
        row.addView(
            makeChip(
                (result.total - result.needBuy).coerceAtLeast(0),
                "库存够用",
                R.color.elem_good,
            )
        )
        row.addView(makeChip(result.needBuyQty, "建议采购量", R.color.elem_warn))
    }

    private fun makeChip(number: Int, label: String, colorRes: Int): TextView {
        val color = ContextCompat.getColor(this, colorRes)
        val numberText = number.toString()
        val labelText = SpannableStringBuilder("$numberText  $label")
        labelText.setSpan(StyleSpan(Typeface.BOLD), 0, numberText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        labelText.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(this, R.color.elem_text)),
            0,
            numberText.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        val chip = TextView(this).apply {
            text = labelText
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_muted))
            textSize = 12f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(ContextCompat.getColor(this@MainActivity, R.color.elem_panel))
                setStroke(dp(1), ColorUtils.setAlphaComponent(color, 150))
            }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        params.marginEnd = dp(8)
        chip.layoutParams = params
        return chip
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
    }

    private fun fillBatchSpinner(spinner: Spinner, items: List<BatchItem>, selected: Int?) {
        val labels = mutableListOf("请选择文件")
        items.forEach { labels.add("${it.filename} · ${it.count}项") }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val index = items.indexOfFirst { it.id == selected }
        spinner.setSelection(if (index >= 0) index + 1 else 0)
    }

    private fun showBatchManager() {
        if (bomBatches.isEmpty() && purchaseBatches.isEmpty()) {
            toast("暂无历史批次，请先导入文件")
            return
        }
        val entries = bomBatches.map { Triple("BOM", "BOM · ${it.filename}", it) } +
            purchaseBatches.map { Triple("采购", "采购 · ${it.filename}", it) }
        val labels = entries.map { "${it.second} · ${it.third.count}项\n${it.third.createdAt}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("批次管理")
            .setItems(labels) { _, which ->
                val batch = entries[which].third
                MaterialAlertDialogBuilder(this)
                    .setTitle(batch.filename)
                    .setItems(arrayOf("选用该批次", "删除该批次")) { _, action ->
                        if (action == 0) {
                            if (batch.kind == "bom") {
                                selectedBomBatchId = batch.id
                                clearOtherBatch("bom")
                                fillBatchSpinner(binding.spinnerBomBatch, bomBatches, selectedBomBatchId)
                                updateBomActions()
                                loadBomCompare()
                            } else {
                                selectedPurchaseBatchId = batch.id
                                clearOtherBatch("purchase")
                                fillBatchSpinner(binding.spinnerPurchaseBatch, purchaseBatches, selectedPurchaseBatchId)
                                updateBomActions()
                                toast("已选择采购表：${batch.filename}")
                            }
                        } else {
                            confirmDeleteBatch(batch)
                        }
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun confirmDeleteBatch(batch: BatchItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle("删除批次")
            .setMessage("确认删除「${batch.filename}」？删除后记录不可恢复，不影响已入库库存。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                runAsync({ ApiClient.deleteBatch(this, batch.id) }) {
                    if (selectedBomBatchId == batch.id) selectedBomBatchId = null
                    if (selectedPurchaseBatchId == batch.id) selectedPurchaseBatchId = null
                    toast("已删除该批次")
                    loadBatches()
                }
            }
            .show()
    }

    private fun chooseMaterialType(uri: Uri) {
        val input = EditText(this).apply {
            hint = "项目名称（必填），如 加热台控制器 V1.1"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val wrapper = LinearLayout(this).apply {
            setPadding(48, 20, 48, 0)
            addView(input)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("填写项目名称")
            .setView(wrapper)
            .setNegativeButton("取消", null)
            .setPositiveButton("下一步", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val project = input.text?.toString()?.trim().orEmpty()
                if (project.isBlank()) {
                    toast("请填写项目名称")
                    return@setOnClickListener
                }
                dialog.dismiss()
                pickMaterialKind(uri, project)
            }
        }
        dialog.show()
    }

    private fun pickMaterialKind(uri: Uri, project: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle("选择文件类型")
            .setItems(arrayOf("PCB 器件表（BOM）", "采购表")) { _, which ->
                uploadMaterial(uri, if (which == 0) "bom" else "purchase", project)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun uploadMaterial(uri: Uri, kind: String, project: String) {
        runAsync({
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            if (bytes.isEmpty()) throw IllegalStateException("文件内容为空")
            var name = uri.lastPathSegment ?: "upload.xlsx"
            if (!name.lowercase().endsWith(".xlsx") && !name.lowercase().endsWith(".xlsm")) {
                name = "upload.xlsx"
            }
            ApiClient.uploadMaterial(this, bytes, name, kind, project, false, true)
        }) { json ->
            val batch = json.optJSONObject("batch")
            val count = json.optInt("count")
            if (batch != null) {
                if (kind == "bom") {
                    selectedBomBatchId = batch.optInt("id")
                    selectedPurchaseBatchId = null
                } else {
                    selectedPurchaseBatchId = batch.optInt("id")
                    selectedBomBatchId = null
                }
            }
            toast(if (kind == "bom") "BOM 导入成功：$count 项" else "采购表导入成功：$count 项（待确认入库）")
            updateBomActions()
            loadBatches()
            if (kind == "purchase") showPurchasePreview()
        }
    }

    private fun confirmDeduct() {
        val boards = binding.inputBomBoards.text?.toString()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        runAsync({ ApiClient.deductPreview(this, boards, selectedBomBatchId) }) { preview ->
            val message = if (preview.shortageKinds > 0) {
                "共 ${preview.total} 种器件，将扣减 ${preview.deductQty} 件；" +
                    "其中 ${preview.shortageKinds} 种库存不足（缺 ${preview.shortageQty}），将按可用库存部分扣减。确认？"
            } else {
                "共 ${preview.total} 种器件，将按 $boards 板需求扣减库存 ${preview.deductQty} 件。确认？"
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("确认扣库")
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("确认扣库") { _, _ ->
                    runAsync({
                        ApiClient.deductStock(
                            this,
                            boards,
                            selectedBomBatchId,
                            preview.shortageKinds > 0,
                        )
                    }) { json ->
                        toast("扣库完成：${json.optInt("count")} 种，共 ${json.optInt("deducted")} 件")
                        loadBomCompare()
                        loadInventory()
                        refreshStats()
                    }
                }
                .show()
        }
    }

    private fun showPurchasePreview() {
        runAsync({ ApiClient.purchasePreview(this, selectedPurchaseBatchId) }) { data ->
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 24, 48, 8)
            }
            val summary = TextView(this).apply {
                text = "共 ${data.total} 项 · 已匹配 ${data.matched} · 待配对 ${data.unmatched} · 采购 ${data.qty} 件"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
                textSize = 13f
            }
            val scroll = ScrollView(this)
            val listText = TextView(this).apply {
                val builder = StringBuilder()
                data.items.take(80).forEach { item ->
                    builder.append(if (item.matched) "✓ " else "✗ ")
                        .append(item.comment)
                        .append(" ×")
                        .append(item.qty)
                    if (item.matched) {
                        builder.append(" → ").append(item.stockComment.ifBlank { item.stockKey })
                    } else {
                        builder.append("（未配对）")
                    }
                    builder.append("\n")
                }
                if (data.items.size > 80) builder.append("… 其余 ${data.items.size - 80} 条")
                text = builder.toString().ifBlank { "没有可入库的条目" }
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_muted))
                textSize = 12f
                setPadding(0, 16, 0, 0)
            }
            scroll.addView(listText)
            val checkbox = CheckBox(this).apply {
                text = "未配对型号自动新建库存"
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
            }
            content.addView(summary)
            content.addView(scroll, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ))
            content.addView(checkbox)

            val dialog = MaterialAlertDialogBuilder(this)
                .setTitle(if (data.applied) "采购表（已入库）" else "采购表配对预览")
                .setView(content)
                .setNegativeButton("关闭", null)
                .setPositiveButton(if (data.applied) "已确认入库" else "确认入库", null)
                .create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    if (data.applied) {
                        toast("该采购表已确认入库")
                        return@setOnClickListener
                    }
                    applyPurchase(data.batchId, checkbox.isChecked, dialog)
                }
            }
            dialog.show()
        }
    }

    private fun applyPurchase(batchId: Int, createMissing: Boolean, dialog: AlertDialog) {
        runAsync({ ApiClient.applyPurchase(this, batchId, createMissing) }) { json ->
            val skipped = json.optJSONArray("skipped")?.length() ?: 0
            toast(
                "入库完成：${json.optInt("count")} 种，共 ${json.optInt("stock_added")} 件" +
                    if (skipped > 0) "，跳过 $skipped 种" else ""
            )
            dialog.dismiss()
            loadInventory()
            refreshStats()
        }
    }

    // ---------------- 添加料盒 / 批量放入 ----------------

    private fun showAddBinDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 0)
        }
        val codeInput = EditText(this).apply {
            hint = "料盒码，如 A-01-01"
            setText(currentCode)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val nameInput = EditText(this).apply {
            hint = "名称（可选）"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val noteInput = EditText(this).apply {
            hint = "备注（可选）"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        container.addView(codeInput)
        container.addView(nameInput)
        container.addView(noteInput)

        MaterialAlertDialogBuilder(this)
            .setTitle("添加料盒")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val code = codeInput.text?.toString()?.trim().orEmpty()
                val name = nameInput.text?.toString()?.trim().orEmpty()
                val note = noteInput.text?.toString()?.trim().orEmpty()
                if (code.isBlank()) {
                    toast("料盒码不能为空")
                    return@setPositiveButton
                }
                runAsync({ ApiClient.createBin(this, code, name, note) }) {
                    toast("已添加料盒 $code")
                    loadBoxes()
                    refreshStats()
                }
            }
            .show()
    }

    private fun chooseBinForBatch(title: String, onSelected: (BinItem) -> Unit) {
        if (allBins.isEmpty()) {
            toast("暂无料盒，请先添加料盒")
            return
        }
        val labels = allBins
            .map { "${it.code} · ${it.name}（${it.count} 种）" }
            .toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setItems(labels) { _, which -> onSelected(allBins[which]) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showBinAssignDialog() {
        chooseBinForBatch("选择料盒（批量放入）") { bin -> pickPartsForBin(bin.code) }
    }

    private fun pickPartsForBin(code: String) {
        runAsync({ ApiClient.parts(this, query = "") }) { parts ->
            val candidates = parts.filter { it.location != code }
            if (candidates.isEmpty()) {
                toast("没有可放入的元器件")
                return@runAsync
            }
            showBinMemberDialog("add", code, candidates)
        }
    }

    private fun showBinRemoveDialog() {
        chooseBinForBatch("选择料盒（批量移除）") { bin -> pickPartsToRemove(bin.code) }
    }

    private fun pickPartsToRemove(code: String) {
        runAsync({ ApiClient.binDetail(this, code) }) { detail ->
            if (detail.parts.isEmpty()) {
                toast("该料盒暂无元件")
                return@runAsync
            }
            showBinMemberDialog("remove", code, detail.parts)
        }
    }

    /** 批量放入 / 移出弹窗：分类筛选 + 全选 + 多选列表。 */
    private fun showBinMemberDialog(mode: String, code: String, parts: List<PartItem>) {
        val view = layoutInflater.inflate(R.layout.dialog_bin_member, null)
        Lang.apply(view)
        val spinner = view.findViewById<Spinner>(R.id.spinnerCategory)
        val checkAll = view.findViewById<CheckBox>(R.id.checkAll)
        val txtSelected = view.findViewById<TextView>(R.id.txtSelected)
        val host = view.findViewById<LinearLayout>(R.id.partsHost)

        val categories = parts
            .map { it.category.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        val categoryOptions = listOf("全部分类") + categories
        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            categoryOptions,
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }

        val selected = mutableSetOf<Int>()
        var updating = false

        fun currentParts(): List<PartItem> {
            val index = spinner.selectedItemPosition
            return if (index <= 0) parts else parts.filter { it.category.trim() == categoryOptions[index] }
        }

        fun updateCount() {
            val visible = currentParts()
            val checkedVisible = visible.count { selected.contains(it.id) }
            txtSelected.text = "已选 $checkedVisible / ${visible.size}"
            updating = true
            checkAll.isChecked = visible.isNotEmpty() && checkedVisible == visible.size
            updating = false
        }

        fun render() {
            host.removeAllViews()
            val visible = currentParts()
            if (visible.isEmpty()) {
                host.addView(TextView(this).apply {
                    text = "该分类下暂无元器件"
                    textSize = 12f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_muted))
                    setPadding(0, 24, 0, 24)
                })
            } else {
                visible.forEach { part ->
                    host.addView(CheckBox(this).apply {
                        text = "${part.comment} · ${part.footprint.ifBlank { "-" }} · 库存 ${part.stock}"
                        textSize = 13f
                        setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
                        isChecked = selected.contains(part.id)
                        setOnCheckedChangeListener { _, isChecked ->
                            if (isChecked) selected.add(part.id) else selected.remove(part.id)
                            updateCount()
                        }
                    })
                }
            }
            updateCount()
        }

        checkAll.setOnCheckedChangeListener { _, isChecked ->
            if (updating) return@setOnCheckedChangeListener
            val visible = currentParts()
            if (isChecked) visible.forEach { selected.add(it.id) } else visible.forEach { selected.remove(it.id) }
            render()
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                render()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        render()

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (mode == "add") "选择元器件放入 $code" else "从 $code 移出元器件")
            .setView(view)
            .setNegativeButton("取消", null)
            .setPositiveButton(if (mode == "add") "放入" else "移出", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (selected.isEmpty()) {
                toast("请至少选择一个元器件")
                return@setOnClickListener
            }
            val ids = selected.toList()
            if (mode == "add") {
                runAsync({ ApiClient.assignBin(this, code, ids) }) { json ->
                    toast("已放入 ${json.optInt("count")} 种元器件到 $code")
                    dialog.dismiss()
                    loadBoxes()
                    refreshStats()
                }
            } else {
                runAsync({ ApiClient.removeBinParts(this, code, ids) }) { json ->
                    toast("已从 $code 移出 ${json.optInt("count")} 种元器件")
                    dialog.dismiss()
                    loadBoxes()
                    refreshStats()
                    binding.txtStatus.text = "已从 $code 移出 ${json.optInt("count")} 种元器件"
                }
            }
        }
    }

    // ---------------- 供应商管理 ----------------

    private fun loadSuppliers() {
        runAsync({ ApiClient.suppliers(this, SessionStore.isAdmin(this)) }) { items ->
            allSuppliers = items
            filterSuppliers()
        }
    }

    private fun filterSuppliers() {
        val q = binding.inputSupplierSearch.text?.toString()?.trim().orEmpty().lowercase()
        val rows = allSuppliers.filter { supplier ->
            q.isBlank() || listOf(supplier.name, supplier.productTypes, supplier.note, supplier.link)
                .joinToString(" ")
                .lowercase()
                .contains(q)
        }
        supplierAdapter.submit(rows)
        binding.supplierEmpty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        binding.supplierEmpty.text = if (allSuppliers.isEmpty()) "暂无供应商" else "没有匹配的供应商"
    }

    private fun showSupplierActions(supplier: SupplierItem) {
        val isAdmin = SessionStore.isAdmin(this)
        val actions = mutableListOf("打开链接", "复制链接")
        if (isAdmin) {
            actions.add("编辑")
            actions.add(if (supplier.archived) "恢复" else "归档")
        }
        val detail = buildString {
            append("商品类型：")
            append(supplier.types.joinToString("、").ifBlank { "—" })
            append("\n链接：")
            append(supplier.link.ifBlank { "—" })
            if (supplier.note.isNotBlank()) append("\n备注：").append(supplier.note)
            if (supplier.updatedBy.isNotBlank()) {
                append("\n维护：").append(supplier.updatedBy).append(" ").append(supplier.updatedAt)
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(supplier.name + if (supplier.archived) "（已归档）" else "")
            .setMessage(detail)
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    "打开链接" -> openSupplierLink(supplier)
                    "复制链接" -> copySupplierLink(supplier)
                    "编辑" -> showSupplierForm(supplier)
                    "恢复" -> restoreSupplier(supplier)
                    "归档" -> archiveSupplier(supplier)
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun openSupplierLink(supplier: SupplierItem) {
        if (supplier.link.isBlank()) {
            toast("该供应商暂无链接")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(supplier.link)))
        } catch (e: ActivityNotFoundException) {
            toast("未找到可打开链接的应用")
        }
    }

    private fun copySupplierLink(supplier: SupplierItem) {
        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("供应商链接", supplier.link))
        toast("链接已复制")
    }

    private fun showSupplierForm(supplier: SupplierItem?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 20, 48, 0)
        }
        fun field(hintText: String, value: String) = EditText(this).apply {
            hint = hintText
            setText(value)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
        }
        val nameInput = field("供应商名称（必填），如 立创商城", supplier?.name.orEmpty())
        val typesInput = field("主要商品类型（必填），多个用逗号分隔", supplier?.productTypes.orEmpty())
        val linkInput = field("链接（必填），如 https://www.szlcsc.com", supplier?.link.orEmpty())
        val noteInput = field("备注（选填）", supplier?.note.orEmpty())
        container.addView(nameInput)
        container.addView(typesInput)
        container.addView(linkInput)
        container.addView(noteInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(if (supplier == null) "新增供应商" else "编辑供应商")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val name = nameInput.text?.toString()?.trim().orEmpty()
                val types = typesInput.text?.toString()?.trim().orEmpty()
                val link = linkInput.text?.toString()?.trim().orEmpty()
                val note = noteInput.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) {
                    toast("请填写供应商名称")
                    return@setPositiveButton
                }
                if (types.isBlank()) {
                    toast("请填写主要商品类型")
                    return@setPositiveButton
                }
                if (link.isBlank()) {
                    toast("请填写链接")
                    return@setPositiveButton
                }
                runAsync({
                    if (supplier == null) {
                        ApiClient.createSupplier(this, name, types, link, note)
                    } else {
                        ApiClient.updateSupplier(this, supplier.id, name, types, link, note)
                    }
                }) {
                    toast(if (supplier == null) "已新增供应商" else "已更新供应商")
                    loadSuppliers()
                }
            }
            .show()
    }

    private fun archiveSupplier(supplier: SupplierItem) {
        MaterialAlertDialogBuilder(this)
            .setTitle("归档供应商")
            .setMessage("确认归档「${supplier.name}」？归档后普通用户不再看到，可随时恢复。")
            .setNegativeButton("取消", null)
            .setPositiveButton("归档") { _, _ ->
                runAsync({ ApiClient.archiveSupplier(this, supplier.id) }) {
                    toast("已归档 ${supplier.name}")
                    loadSuppliers()
                }
            }
            .show()
    }

    private fun restoreSupplier(supplier: SupplierItem) {
        runAsync({ ApiClient.restoreSupplier(this, supplier.id) }) {
            toast("已恢复 ${supplier.name}")
            loadSuppliers()
        }
    }

    private fun loadTransactions() {
        runAsync({ ApiClient.transactions(this, username = txUserFilter) }) { items ->
            txAdapter.submit(items)
            binding.txEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showTxUserFilter() {
        runAsync({ ApiClient.transactionUsers(this) }) { users ->
            val options = (listOf("全部用户") + users).toTypedArray()
            val checked = if (txUserFilter.isBlank()) 0 else options.indexOf(txUserFilter).coerceAtLeast(0)
            MaterialAlertDialogBuilder(this)
                .setTitle("按操作用户筛选")
                .setSingleChoiceItems(options, checked) { dialog, which ->
                    txUserFilter = if (which == 0) "" else options[which]
                    binding.btnTxFilter.text = if (txUserFilter.isBlank()) "全部用户" else txUserFilter
                    dialog.dismiss()
                    loadTransactions()
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    private fun loadUsers() {
        runAsync({ ApiClient.users(this) }) { users ->
            renderUsers(users)
        }
    }

    private fun renderUsers(users: List<UserItem>) {
        val container = binding.userListContainer
        container.removeAllViews()
        if (users.isEmpty()) {
            container.addView(detailText("暂无用户", R.color.elem_dim))
            return
        }
        users.forEach { user ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 12, 0, 12)
            }
            val info = TextView(this).apply {
                text = buildString {
                    append(user.displayName.ifBlank { user.username })
                    append("\n")
                    append(user.username)
                    if (user.email.isNotBlank()) append(" · ${user.email}")
                    append(" · ")
                    append(statusLabel(user.status))
                    append(" · ")
                    append(if (user.role == "admin") "管理员" else "普通用户")
                }
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_muted))
                textSize = 12f
            }
            row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val action = TextView(this).apply {
                textSize = 12f
                setPadding(16, 8, 16, 8)
                setBackgroundResource(R.drawable.bg_button_ghost)
            }
            when (user.status) {
                "pending" -> {
                    action.text = "通过"
                    action.setTextColor(ContextCompat.getColor(this, R.color.elem_accent))
                    action.setOnClickListener { changeUserStatus(user.id, "approve") }
                }
                "active" -> {
                    action.text = "停用"
                    action.setTextColor(ContextCompat.getColor(this, R.color.elem_bad))
                    action.setOnClickListener { changeUserStatus(user.id, "disabled") }
                }
                else -> {
                    action.text = "启用"
                    action.setTextColor(ContextCompat.getColor(this, R.color.elem_accent))
                    action.setOnClickListener { changeUserStatus(user.id, "active") }
                }
            }
            row.addView(action)
            container.addView(row)
            container.addView(View(this).apply {
                setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.elem_line_soft))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1))
        }
    }

    private fun changeUserStatus(userId: Int, action: String) {
        runAsync({
            if (action == "approve") {
                ApiClient.approveUser(this, userId)
            } else {
                ApiClient.setUserStatus(this, userId, action)
            }
        }) {
            toast("操作成功")
            loadUsers()
            refreshStats()
        }
    }

    // ---------------- 扫码 / 料盒 ----------------

    private fun startScan() {
        val options = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES)
            .setPrompt("扫描料盒二维码 / 条形码")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
        scanLauncher.launch(options)
    }

    private fun extractBinCode(raw: String): String {
        var text = raw.trim()
        if (text.contains("bin=", ignoreCase = true)) {
            text = text.substringAfter("bin=", text).substringBefore("&")
        } else if (text.contains("/bins/", ignoreCase = true)) {
            text = text.substringAfter("/bins/").substringBefore("?").trimEnd('/')
        }
        return text.trim()
    }

    private fun lookupBin(code: String) {
        val target = code.trim()
        if (target.isBlank()) {
            toast("请输入或扫描料盒码")
            return
        }
        binding.progress.visibility = View.VISIBLE
        binding.txtStatus.text = "正在查询 $target …"
        executor.execute {
            try {
                val detail = ApiClient.binDetail(this, target)
                runOnUiThread {
                    currentCode = detail.code
                    binding.inputBin.setText(detail.code)
                    binding.txtStatus.text = "${detail.name} · ${detail.summary}"
                    binding.progress.visibility = View.GONE
                    showBinDialog(detail)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    binding.progress.visibility = View.GONE
                    binding.txtStatus.text = "查询失败"
                    handleError(e)
                }
            }
        }
    }

    private fun showBinDialog(detail: BinDetail) {
        binDialog?.dismiss()
        val dialogBinding = DialogBinDetailBinding.inflate(layoutInflater)
        Lang.apply(dialogBinding.root)
        dialogBinding.txtBinSummary.text = detail.summary
        val adapter = PartAdapter(
            showEdit = SessionStore.isAdmin(this),
            onEdit = { part -> showPartDialog(part) },
            onCustomAdjust = { part -> showAdjustDialog(part) },
        )
        dialogBinding.binPartList.layoutManager = LinearLayoutManager(this)
        dialogBinding.binPartList.adapter = adapter
        adapter.submit(detail.parts)

        binDialog = MaterialAlertDialogBuilder(this)
            .setTitle("${detail.name} · ${detail.code}")
            .setView(dialogBinding.root)
            .setPositiveButton("关闭", null)
            .create()
        binDialog?.show()
    }

    private fun confirmAdjust(part: PartItem, delta: Int, reason: String = "扫码调整") {
        val next = part.stock + delta
        MaterialAlertDialogBuilder(this)
            .setTitle("确认调整库存")
            .setMessage("${part.comment}\n变动 ${if (delta > 0) "+" else ""}$delta，调整后库存 $next")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认") { _, _ -> doAdjust(part, delta, reason) }
            .show()
    }

    private fun showAdjustDialog(part: PartItem) {
        val dialogBinding = DialogAdjustBinding.inflate(layoutInflater)
        Lang.apply(dialogBinding.root)
        dialogBinding.txtAdjustInfo.text =
            "${part.comment} ${part.footprint} · 当前 ${part.stock}"
        dialogBinding.inputDelta.setText("1")
        dialogBinding.inputReason.setText(if (part.status == "bad") "补货入库" else "手动调整")

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("出入库调整")
            .setView(dialogBinding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("确认", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val delta = dialogBinding.inputDelta.text?.toString()?.toIntOrNull()
                if (delta == null || delta == 0) {
                    toast("请输入非零整数")
                    return@setOnClickListener
                }
                val reason = dialogBinding.inputReason.text?.toString()?.ifBlank { "手动调整" } ?: "手动调整"
                dialog.dismiss()
                confirmAdjust(part, delta, reason)
            }
        }
        dialog.show()
    }

    private fun doAdjust(part: PartItem, delta: Int, reason: String) {
        runAsync({ ApiClient.adjust(this, part.id, delta, reason) }) { balance ->
            toast("调整成功，现库存 $balance")
            refreshStats()
            when (currentView) {
                "inventory" -> loadInventory()
                "alerts" -> loadAlerts()
                "boxes" -> loadBoxes()
                "transactions" -> loadTransactions()
            }
            if (currentCode.isNotBlank() && binDialog?.isShowing == true) {
                lookupBin(currentCode)
            }
        }
    }

    // ---------------- 库存管理 ----------------

    private fun showInventoryManageMenu() {
        val actions = arrayOf("新增元器件", "导入 CSV", "导出 CSV")
        MaterialAlertDialogBuilder(this)
            .setTitle("库存管理")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> showPartDialog(null)
                    1 -> importCsvLauncher.launch("*/*")
                    2 -> exportCsv()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun chooseImportMode(uri: Uri) {
        val modes = arrayOf("合并更新（推荐）", "覆盖初始化")
        MaterialAlertDialogBuilder(this)
            .setTitle("选择导入方式")
            .setItems(modes) { _, which ->
                uploadCsv(uri, if (which == 0) "merge" else "replace")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun uploadCsv(uri: Uri, mode: String) {
        runAsync({
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            if (bytes.isEmpty()) throw IllegalStateException("文件内容为空")
            val name = uri.lastPathSegment?.takeIf { it.endsWith(".csv", true) } ?: "import.csv"
            ApiClient.importCsv(this, bytes, name, mode)
        }) { json ->
            toast("导入完成：${json.optInt("count")} 项")
            loadInventory()
            refreshStats()
        }
    }

    private fun exportCsv() {
        runAsync({ ApiClient.exportCsv(this) }) { bytes ->
            shareCsv(bytes)
        }
    }

    private fun shareCsv(bytes: ByteArray) {
        val file = File(cacheDir, "元器件库存信息.csv")
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "导出库存 CSV"))
    }

    private fun showPartDialog(part: PartItem?) {
        val dialogBinding = DialogPartEditBinding.inflate(layoutInflater)
        Lang.apply(dialogBinding.root)
        var editingPart = part
        var dialog: AlertDialog? = null
        var suppressSuggest = false
        val handler = Handler(Looper.getMainLooper())
        val pending = mutableMapOf<String, Runnable>()

        fun fillForm(item: PartItem) {
            suppressSuggest = true
            dialogBinding.inputPartComment.setText(item.comment)
            dialogBinding.inputPartFootprint.setText(item.footprint)
            dialogBinding.inputPartDesignator.setText(item.designator)
            dialogBinding.inputPartStock.setText(item.stock.toString())
            dialogBinding.inputPartPrice.setText(if (item.price > 0) item.price.toString() else "")
            dialogBinding.inputPartCategory.setText(item.category)
            dialogBinding.inputPartLocation.setText(item.location)
            dialogBinding.inputPartSupplier.setText(item.supplier)
            dialogBinding.inputPartNote.setText(item.note)
            suppressSuggest = false
        }

        if (part != null) fillForm(part) else dialogBinding.inputPartStock.setText("0")

        val commentBox = dialogBinding.suggestPartComment
        val locationBox = dialogBinding.suggestPartLocation

        fun clearSuggest(box: LinearLayout) {
            box.removeAllViews()
            box.visibility = View.GONE
        }

        fun applySuggestion(item: PartItem) {
            pending.values.forEach { handler.removeCallbacks(it) }
            pending.clear()
            editingPart = item
            dialog?.setTitle("编辑元器件（已载入档案）")
            fillForm(item)
            clearSuggest(commentBox)
            clearSuggest(locationBox)
            toast("已载入 ${item.comment} 的档案，保存将更新该元器件")
        }

        fun renderSuggest(box: LinearLayout, items: List<PartItem>) {
            box.removeAllViews()
            if (items.isEmpty()) {
                box.addView(TextView(this).apply {
                    text = "没有匹配的元器件，可直接新建"
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_dim))
                    setPadding(24, 12, 24, 12)
                })
                box.visibility = View.VISIBLE
                return
            }
            items.forEach { item ->
                val title = "${item.comment} · ${item.footprint.ifBlank { "-" }}"
                val meta = buildString {
                    append(item.category.ifBlank { "未分类" })
                    append(" · 库存 ").append(item.stock)
                    append(" · 库位 ").append(item.location.ifBlank { "未上架" })
                }
                val label = SpannableStringBuilder().apply {
                    append(title)
                    setSpan(
                        ForegroundColorSpan(ContextCompat.getColor(this@MainActivity, R.color.elem_text)),
                        0,
                        title.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                    setSpan(StyleSpan(Typeface.BOLD), 0, title.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    append("\n").append(meta)
                    setSpan(
                        ForegroundColorSpan(ContextCompat.getColor(this@MainActivity, R.color.elem_muted)),
                        title.length + 1,
                        length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                box.addView(TextView(this).apply {
                    setText(label)
                    textSize = 12f
                    setPadding(24, 14, 24, 14)
                    setBackgroundResource(R.drawable.bg_input)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = 6 }
                    setOnClickListener { applySuggestion(item) }
                })
            }
            box.visibility = View.VISIBLE
        }

        fun searchSuggest(box: LinearLayout, field: String, keyword: String) {
            executor.execute {
                try {
                    val items = ApiClient.suggestParts(this, field, keyword)
                    runOnUiThread {
                        val current = if (field == "comment") {
                            dialogBinding.inputPartComment.text?.toString()?.trim().orEmpty()
                        } else {
                            dialogBinding.inputPartLocation.text?.toString()?.trim().orEmpty()
                        }
                        if (current == keyword) renderSuggest(box, items)
                    }
                } catch (e: Exception) {
                    // 联想失败不打断录入
                }
            }
        }

        fun attachSuggest(input: EditText, box: LinearLayout, field: String) {
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (suppressSuggest) return
                    pending.remove(field)?.let { handler.removeCallbacks(it) }
                    val keyword = s?.toString()?.trim().orEmpty()
                    if (keyword.isBlank()) {
                        clearSuggest(box)
                        return
                    }
                    val task = Runnable { searchSuggest(box, field, keyword) }
                    pending[field] = task
                    handler.postDelayed(task, 300)
                }

                override fun afterTextChanged(s: Editable?) = Unit
            })
        }

        attachSuggest(dialogBinding.inputPartComment, commentBox, "comment")
        attachSuggest(dialogBinding.inputPartLocation, locationBox, "location")

        val alert = MaterialAlertDialogBuilder(this)
            .setTitle(if (part == null) "新增元器件" else "编辑元器件")
            .setView(dialogBinding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .apply {
                if (part != null) setNeutralButton("归档", null)
            }
            .create()
        dialog = alert

        alert.setOnShowListener {
            if (part != null) {
                alert.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("归档元器件")
                        .setMessage("确认归档「${part.comment}」？归档后不再出现在库存列表，历史流水保留。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("归档") { _, _ ->
                            runAsync({ ApiClient.archivePart(this, part.id) }) {
                                toast("已归档")
                                alert.dismiss()
                                loadInventory()
                                refreshStats()
                            }
                        }
                        .show()
                }
            }
            alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val comment = dialogBinding.inputPartComment.text?.toString()?.trim().orEmpty()
                if (comment.isBlank()) {
                    toast("型号不能为空")
                    return@setOnClickListener
                }
                val payload = mapOf<String, Any?>(
                    "comment" to comment,
                    "footprint" to dialogBinding.inputPartFootprint.text?.toString()?.trim().orEmpty(),
                    "designator" to dialogBinding.inputPartDesignator.text?.toString()?.trim().orEmpty(),
                    "stock" to (dialogBinding.inputPartStock.text?.toString()?.toIntOrNull() ?: 0),
                    "price" to dialogBinding.inputPartPrice.text?.toString()?.toDoubleOrNull(),
                    "category" to dialogBinding.inputPartCategory.text?.toString()?.trim().orEmpty(),
                    "location" to dialogBinding.inputPartLocation.text?.toString()?.trim().orEmpty(),
                    "supplier" to dialogBinding.inputPartSupplier.text?.toString()?.trim().orEmpty(),
                    "note" to dialogBinding.inputPartNote.text?.toString()?.trim().orEmpty(),
                )
                val target = editingPart
                runAsync({
                    if (target == null) {
                        ApiClient.createPart(this, payload)
                    } else {
                        ApiClient.updatePart(this, target.id, payload)
                    }
                }) {
                    toast(if (target == null) "已新增元器件" else "已保存修改")
                    alert.dismiss()
                    loadInventory()
                    refreshStats()
                }
            }
        }
        alert.show()
    }

    // ---------------- 设置 ----------------

    private fun showChangePasswordDialog() {
        val dialogBinding = DialogChangePasswordBinding.inflate(layoutInflater)
        Lang.apply(dialogBinding.root)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("修改密码")
            .setView(dialogBinding.root)
            .setNegativeButton("取消", null)
            .setPositiveButton("确认修改", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val oldPassword = dialogBinding.inputOldPassword.text?.toString().orEmpty()
                val newPassword = dialogBinding.inputNewPassword.text?.toString().orEmpty()
                val confirm = dialogBinding.inputNewPassword2.text?.toString().orEmpty()
                when {
                    oldPassword.isBlank() -> return@setOnClickListener toast("请输入原密码")
                    newPassword.length < 6 -> return@setOnClickListener toast("新密码至少 6 位")
                    newPassword != confirm -> return@setOnClickListener toast("两次输入的新密码不一致")
                }
                runAsync({ ApiClient.changePassword(this, oldPassword, newPassword) }) { message ->
                    dialog.dismiss()
                    toast(message)
                    SessionStore.clear(this)
                    goLogin()
                }
            }
        }
        dialog.show()
    }

    private fun showChangeEmailDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }

        fun dialogInput(hintText: String): EditText = EditText(this).apply {
            hint = hintText
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_dim))
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), 0, dp(14), 0)
        }

        val emailInput = dialogInput("新邮箱，如 name@qq.com").apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50),
            )
        }
        val codeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }
        val codeInput = dialogInput("6 位验证码").apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            layoutParams = LinearLayout.LayoutParams(0, dp(50), 1f)
        }
        val sendButton = AppCompatButton(this).apply {
            text = "发送验证码"
            textSize = 12f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_accent))
            setBackgroundResource(R.drawable.bg_button_ghost)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(50),
            ).apply { marginStart = dp(8) }
        }
        codeRow.addView(codeInput)
        codeRow.addView(sendButton)
        val tip = TextView(this).apply {
            text = "验证码将发送到新邮箱，验证通过后立即换绑。"
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_dim))
            setPadding(0, dp(10), 0, 0)
        }
        container.addView(emailInput)
        container.addView(codeRow)
        container.addView(tip)

        val handler = Handler(Looper.getMainLooper())
        var countdown: Runnable? = null

        fun startCountdown(seconds: Int) {
            countdown?.let { handler.removeCallbacks(it) }
            var left = seconds
            sendButton.isEnabled = false
            sendButton.text = "${left}s 后重发"
            val task = object : Runnable {
                override fun run() {
                    left -= 1
                    if (left <= 0) {
                        sendButton.isEnabled = true
                        sendButton.text = "发送验证码"
                        return
                    }
                    sendButton.text = "${left}s 后重发"
                    handler.postDelayed(this, 1000)
                }
            }
            countdown = task
            handler.postDelayed(task, 1000)
        }

        sendButton.setOnClickListener {
            val email = emailInput.text?.toString()?.trim().orEmpty()
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                toast("请输入正确的邮箱地址")
                return@setOnClickListener
            }
            runAsync({ ApiClient.sendCode(SessionStore.baseUrl(this), email, "bind") }) { message ->
                toast(message)
                startCountdown(60)
            }
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("换绑邮箱")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("确认换绑", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val email = emailInput.text?.toString()?.trim().orEmpty()
                val code = codeInput.text?.toString()?.trim().orEmpty()
                if (email.isBlank()) {
                    toast("请输入新邮箱")
                    return@setOnClickListener
                }
                if (code.isBlank()) {
                    toast("请输入验证码")
                    return@setOnClickListener
                }
                runAsync({ ApiClient.changeEmail(this, email, code) }) { userJson ->
                    SessionStore.updateUser(this, userJson)
                    toast("邮箱已换绑为 $email")
                    dialog.dismiss()
                    populateUser()
                }
            }
        }
        dialog.show()
    }

    private fun showAiCodeManager() {
        runAsync({ ApiClient.aiCodes(this) }) { items ->
            val labels = (listOf("＋ 新增授权码") +
                items.map { "${it.label} · 创建 ${it.createdAt.take(10)}" }).toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("AI 授权码")
                .setMessage("请求头：X-AI-Code，或查询参数 ?code=；删除后立即失效。")
                .setItems(labels) { _, which ->
                    if (which == 0) {
                        showAiCodeCreateDialog()
                    } else {
                        showAiCodeActions(items[which - 1])
                    }
                }
                .setNegativeButton("关闭", null)
                .show()
        }
    }

    private fun showAiCodeCreateDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val input = EditText(this).apply {
            hint = "备注名称（可选）"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_text))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.elem_dim))
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50),
            )
        }
        container.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle("新增 AI 授权码")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("生成") { _, _ ->
                val label = input.text?.toString()?.trim().orEmpty()
                runAsync({ ApiClient.createAiCode(this, label) }) { item ->
                    val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    manager.setPrimaryClip(ClipData.newPlainText("AI 授权码", item.code))
                    toast("授权码已生成并复制")
                    showAiCodeManager()
                }
            }
            .show()
    }

    private fun showAiCodeActions(item: AiCodeItem) {
        val testUrl = SessionStore.baseUrl(this) + "ai/capabilities?code=" + item.code
        val message = buildString {
            append("授权码：").append(item.code)
            append("\n创建：").append(item.createdAt)
            append("\n最近使用：").append(item.lastUsedAt.ifBlank { "尚未使用" })
            append("\n测试地址：").append(testUrl)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(item.label)
            .setMessage(message)
            .setItems(arrayOf("复制授权码", "复制测试地址", "删除授权码")) { _, which ->
                when (which) {
                    0 -> {
                        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        manager.setPrimaryClip(ClipData.newPlainText("AI 授权码", item.code))
                        toast("授权码已复制")
                    }
                    1 -> {
                        val manager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        manager.setPrimaryClip(ClipData.newPlainText("测试地址", testUrl))
                        toast("测试地址已复制")
                    }
                    else -> {
                        MaterialAlertDialogBuilder(this)
                            .setTitle("删除授权码")
                            .setMessage("确认删除「${item.label}」？删除后使用该码的 AI 将立即失效。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("删除") { _, _ ->
                                runAsync({ ApiClient.deleteAiCode(this, item.id) }) {
                                    toast("已删除授权码")
                                    showAiCodeManager()
                                }
                            }
                            .show()
                    }
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出登录")
            .setMessage("确认退出当前账号？")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出") { _, _ ->
                SessionStore.clear(this)
                goLogin()
            }
            .show()
    }

    private fun handleError(error: Exception) {
        val message = error.message ?: "操作失败"
        if (message.contains("登录") || message.contains("凭证") || message.contains("审批")) {
            SessionStore.clear(this)
            toast(message)
            goLogin()
            return
        }
        toast(message)
    }

    private fun goLogin() {
        startActivity(
            Intent(this, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    private fun detailText(text: String, colorRes: Int): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
    }

    private fun statusLabel(status: String): String = when (status) {
        "pending" -> "待审批"
        "disabled" -> "已停用"
        else -> "已启用"
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
