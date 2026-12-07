package com.example.component_management_system

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import java.util.WeakHashMap

/**
 * 轻量中英文切换：按原文替换的方式翻译界面文案。
 * 用户数据（型号、料盒名、供应商名等）不会命中词典，保持原样。
 */
object Lang {
    private const val PREF = "elem_session"
    private const val KEY = "app_lang"

    private val textOriginals = WeakHashMap<View, String>()
    private val hintOriginals = WeakHashMap<View, String>()

    var isEnglish: Boolean = false
        private set

    private val dict = mapOf(
        // 通用
        "取消" to "Cancel",
        "关闭" to "Close",
        "刷新" to "Refresh",
        "保存" to "Save",
        "编辑" to "Edit",
        "删除" to "Delete",
        "确认" to "Confirm",
        "恢复" to "Restore",
        "归档" to "Archive",
        "放入" to "Put in",
        "移出" to "Remove",
        "生成" to "Generate",
        "取消。" to "Cancel.",
        "确定" to "OK",
        "退出" to "Sign out",
        "退出登录" to "Sign out",
        "登录" to "Sign in",
        "登 录" to "Sign in",
        "注册账号" to "Create account",
        "重置密码" to "Reset password",
        "通过" to "Approve",
        "停用" to "Disable",
        "启用" to "Enable",
        "调整" to "Adjust",
        "查询" to "Search",
        "搜索" to "Search",
        "管理" to "Manage",
        "全选" to "Select all",
        "下载 APK" to "Download APK",
        "上传" to "Upload",
        "上传 APK" to "Upload APK",
        "立即更新" to "Update now",
        "稍后" to "Later",
        "下一步" to "Next",
        "导入" to "Import",
        "扣库" to "Deduct",
        "采购入库" to "Stock in",
        "查看全部 →" to "View all →",
        "打开链接" to "Open link",
        "复制链接" to "Copy link",
        "复制授权码" to "Copy code",
        "复制测试地址" to "Copy test URL",
        "删除授权码" to "Delete access code",
        "确认入库" to "Confirm stock-in",
        "确认扣库" to "Confirm deduction",
        "选用该批次" to "Select this batch",
        "删除该批次" to "Delete batch",
        "删除批次" to "Delete batch",
        "激活该版本" to "Activate this version",
        "删除该版本" to "Delete this version",
        "上传新版本" to "Upload new version",
        "检查更新" to "Check updates",
        "版本管理" to "Version manager",
        "管理 AI 授权码" to "Manage AI codes",
        "＋ 新增供应商" to "＋ Add supplier",
        "＋ 新增授权码" to "＋ Add code",
        "＋ 新增元器件" to "＋ Add component",
        "＋ 新增料盒" to "＋ Add bin",
        "添加料盒" to "Add bin",
        "批量放入" to "Bulk put in",
        "批量移除" to "Bulk remove",
        "打印标签" to "Print labels",
        "导入 CSV" to "Import CSV",
        "导出 CSV" to "Export CSV",
        "导出库存 CSV" to "Export inventory CSV",
        "扫码" to "Scan",
        "修改密码" to "Change password",
        "换绑邮箱" to "Change email",
        "确认换绑" to "Confirm change",
        "确认修改" to "Confirm",
        "确认调整库存" to "Confirm stock adjustment",
        "确认归档" to "Confirm archive",
        "补货入库" to "Restock",
        "扫码调整" to "Scan & adjust",

        // 字段
        "型号" to "Model",
        "封装" to "Footprint",
        "位号" to "Designator",
        "状态" to "Status",
        "分类" to "Category",
        "库存" to "Stock",
        "库位" to "Location",
        "备注" to "Notes",
        "供应商" to "Supplier",
        "单价（¥）" to "Unit Price (¥)",
        "当前库存" to "Current stock",
        "位号（逗号分隔）" to "Designator (comma separated)",
        "位号（逗号分隔）" to "Designator (comma separated)",
        "库位 / 料盒码" to "Location / bin code",
        "型号 / Comment *" to "Model / Comment *",
        "型号 *" to "Model *",
        "供应商名称（必填），如 立创商城" to "Supplier name (required), e.g. LCSC",
        "主要商品类型（必填），多个用逗号分隔" to "Main product types (required), comma separated",
        "链接（必填），如 https://www.szlcsc.com" to "Link (required), e.g. https://www.lcsc.com",
        "备注（选填）" to "Notes (optional)",
        "备注（可选）" to "Notes (optional)",
        "名称（可选）" to "Name (optional)",
        "项目名称（必填），如 加热台控制器 V1.1" to "Project name (required), e.g. Heater controller V1.1",
        "版本号，如 1.3" to "Version, e.g. 1.3",
        "更新说明（可选）" to "Changelog (optional)",
        "如 A-01-01" to "e.g. A-01-01",
        "如 10K / AMS1117-3.3" to "e.g. 10K / AMS1117-3.3",
        "如 R0603 / SOT-223" to "e.g. R0603 / SOT-223",
        "如 R1,R2" to "e.g. R1,R2",
        "电阻 / 电容 / IC" to "Resistor / Capacitor / IC",
        "如 立创商城" to "e.g. LCSC",
        "备注、链接等" to "Notes, links, etc.",
        "如 1 或 -1" to "e.g. 1 or -1",
        "变动数量（正数入库，负数出库）" to "Quantity (positive in, negative out)",
        "原因" to "Reason",
        "手动调整" to "Manual adjustment",
        "补货入库 / 领料出库" to "Restock / Pick out",
        "原密码" to "Current password",
        "新密码" to "New password",
        "确认新密码" to "Confirm new password",
        "请再次输入新密码" to "Re-enter new password",
        "密码" to "Password",
        "注册邮箱" to "Email",
        "邮箱验证码" to "Email code",
        "6 位验证码" to "6-digit code",
        "至少 6 位" to "At least 6 characters",
        "新邮箱，如 name@qq.com" to "New email, e.g. name@example.com",
        "备注名称（可选）" to "Label (optional)",
        "商品类型：" to "Product types: ",
        "商品类型：—" to "Product types: —",
        "结余" to "Balance",
        "总计" to "Total",
        "条目" to "Item",
        "维护" to "Maintained by",
        "料盒码，如 A-01-01" to "Bin code, e.g. A-01-01",
        "搜索型号 / 封装 / 位号 / 库位" to "Search model / footprint / designator / location",
        "搜索料盒码 / 名称" to "Search bin code / name",
        "搜索供应商 / 商品类型 / 备注" to "Search supplier / product type / notes",
        "请输入邮箱或用户名" to "Enter email or username",
        "请输入密码" to "Enter password",
        "请输入邮箱验证码" to "Enter the email code",
        "请输入昵称" to "Enter a nickname",
        "请输入原密码" to "Enter current password",
        "请输入新邮箱" to "Enter new email",
        "请输入验证码" to "Enter the code",
        "请输入或扫描料盒码" to "Enter or scan a bin code",
        "请输入非零整数" to "Enter a non-zero integer",
        "请至少选择一个元器件" to "Select at least one component",
        "请选择文件" to "Select a file",
        "请选择 BOM 文件" to "Select a BOM file",
        "请先选择 BOM 文件" to "Select a BOM file first",
        "请选择 BOM 文件后对比或扣库" to "Select a BOM file to compare or deduct",
        "请填写项目名称" to "Please enter a project name",
        "请填写版本号" to "Please enter a version",
        "请填写供应商名称" to "Please enter a supplier name",
        "请填写主要商品类型" to "Please enter product types",
        "请填写链接" to "Please enter a link",
        "型号不能为空" to "Model is required",
        "料盒码不能为空" to "Bin code is required",
        "没有可放入的元器件" to "No components available",
        "没有匹配的料盒" to "No matching bins",
        "没有匹配的供应商" to "No matching suppliers",
        "没有匹配的元器件，可直接新建" to "No match — create a new one",
        "该料盒暂无元件" to "This bin has no components",
        "该分类下暂无元器件" to "No components in this category",
        "暂无料盒" to "No bins",
        "暂无供应商" to "No suppliers",
        "暂无元器件" to "No components",
        "暂无流水" to "No records",
        "暂无对比数据" to "No comparison data",
        "暂无用户" to "No users",
        "暂无 BOM，请先点击导入" to "No BOM yet. Import one first.",
        "尚未选择 BOM 文件" to "No BOM selected",
        "尚未设置料盒库位" to "No bins configured",
        "暂无历史批次，请先导入文件" to "No batches yet. Import a file first.",
        "该采购表已确认入库" to "This purchase list is already stocked in",
        "没有可入库的条目" to "No items to stock in",
        "选择文件类型" to "Select file type",
        "选择导入方式" to "Select import mode",
        "选择料盒（批量放入）" to "Select bin (bulk put in)",
        "选择料盒（批量移除）" to "Select bin (bulk remove)",
        "选择文件类型" to "Select file type",
        "全部分类" to "All categories",
        "全部用户" to "All users",
        "按操作用户筛选" to "Filter by user",
        "合并更新（推荐）" to "Merge (recommended)",
        "覆盖初始化" to "Replace",
        "未配对型号自动新建库存" to "Create records for unmatched models",
        "采购表配对预览" to "Purchase matching preview",
        "批次管理" to "Batch management",
        "库存管理" to "Inventory management",
        "凭证" to "credentials",
        "审批" to "approval",
        "验证码 5 分钟内有效；注册后需管理员审批，首个账号自动成为管理员" to
            "The code is valid for 5 minutes; new accounts need admin approval, the first account becomes admin automatically",
        "输入注册邮箱获取验证码，验证通过后设置新密码。" to
            "Enter your registered email to get a code, then set a new password.",
        "邮箱找回密码" to "Reset password via email",
        "验证码已发送" to "Code sent",
        "密码已重置" to "Password reset",
        "密码已更新" to "Password updated",
        "密码至少 6 位" to "Password must be at least 6 characters",
        "新密码至少 6 位" to "New password must be at least 6 characters",
        "两次输入的密码不一致" to "Passwords do not match",
        "两次输入的新密码不一致" to "New passwords do not match",
        "请输入正确的邮箱地址" to "Enter a valid email address",
        "请输入邮箱和验证码" to "Enter email and code",
        "注册中…" to "Signing up…",
        "登录中…" to "Signing in…",
        "发送中…" to "Sending…",
        "验证码发送失败" to "Failed to send code",
        "注册失败" to "Sign-up failed",
        "登录失败" to "Sign-in failed",
        "重置失败" to "Reset failed",
        "操作失败" to "Operation failed",
        "查询失败" to "Query failed",
        "文件内容为空" to "File is empty",
        "APK 文件内容为空" to "APK file is empty",
        "APK 已上传" to "APK uploaded",
        "服务器未返回登录凭证" to "The server did not return a token",
        "下载失败：响应为空" to "Download failed: empty response",
        "再按一次退出应用" to "Press back again to exit",
        "注册成功，等待管理员审批后即可登录" to "Registered. You can sign in after admin approval.",
        "注册成功，已自动登录" to "Registered and signed in",
        "已新增供应商" to "Supplier added",
        "已更新供应商" to "Supplier updated",
        "归档供应商" to "Archive supplier",
        "该供应商暂无链接" to "This supplier has no link",
        "未找到可打开链接的应用" to "No app can open this link",
        "供应商链接" to "Supplier link",
        "链接已复制" to "Link copied",
        "新增供应商" to "Add supplier",
        "编辑供应商" to "Edit supplier",
        "新增 AI 授权码" to "Add AI access code",
        "请求头：X-AI-Code，或查询参数 ?code=；删除后立即失效。" to
            "Header: X-AI-Code, or query param ?code=; deleting it takes effect immediately.",
        "授权码已生成并复制" to "Access code generated and copied",
        "授权码已复制" to "Access code copied",
        "测试地址已复制" to "Test URL copied",
        "测试地址" to "Test URL",
        "尚未使用" to "Never used",
        "授权码：" to "Access code: ",
        "已删除授权码" to "Access code deleted",
        "已归档" to "Archived",
        "已恢复" to "Restored",
        "未分类" to "Uncategorized",
        "缺货" to "Out of stock",
        "正常" to "Normal",
        "低库存" to "Low stock",
        "需补货" to "Low stock",
        "空置" to "Empty",
        "充足" to "Sufficient",
        "需采购" to "To purchase",
        "库存够用" to "Stock sufficient",
        "建议采购量" to "Suggested purchase",
        "未上架" to "Not shelved",
        "全部正常" to "All normal",
        "库存健康，暂无预警" to "Stock healthy, no alerts",
        "✅ 库存健康，暂无预警" to "✅ Stock healthy, no alerts",
        "库存健康，暂无预警" to "Stock healthy, no alerts",
        "缺货条目" to "Out of stock",
        "物料品类" to "Component types",
        "库存总量" to "Total stock",
        "料盒数量" to "Bins",
        "重点预警" to "Key alerts",
        "料盒概览" to "Bin overview",
        "仪表盘" to "Dashboard",
        "元器件库" to "Components",
        "料盒布局" to "Bins",
        "库存预警" to "Low stock",
        "BOM 管理" to "BOM",
        "供应商管理" to "Suppliers",
        "出入库记录" to "Stock log",
        "设置与权限" to "Settings",
        "总览" to "Overview",
        "记录" to "Logs",
        "系统" to "System",
        "管理员" to "Admin",
        "普通用户" to "User",
        "待审批" to "Pending",
        "已停用" to "Disabled",
        "已启用" to "Active",
        "账号信息" to "Account",
        "App 版本" to "App version",
        "用户审批与权限" to "User approvals & roles",
        "待审批账号需管理员通过后才能登录" to "Pending accounts need admin approval",
        "第三方调用凭据，可新增、删除" to "Third-party credentials; add or delete",
        "AI 授权码" to "AI access codes",
        "APK 版本管理" to "APK versions",
        "按库位归集的料盒，点击查看盒内元器件" to "Bins grouped by location; tap to view components",
        "常用供应商、主要商品类型与直达链接" to "Suppliers, product types and direct links",
        "仅展示库存为 0 的缺货条目" to "Only out-of-stock items",
        "BOM 库存对比，支持历史批次" to "BOM vs stock, with batch history",
        "最近 200 条出入库流水" to "Latest 200 stock records",
        "扫码 / 料盒码查询" to "Scan / bin code query",
        "对准料盒二维码扫码，或手动输入料盒码" to "Scan the bin QR code or type its code",
        "等待扫码或输入料盒码" to "Waiting for a scan or bin code",
        "元器件库存 · 扫码即查" to "Component inventory · scan to query",
        "登录后可扫码查询料盒、快速出入库与库存预警" to "Sign in to scan bins, adjust stock and view alerts",
        "邮箱注册" to "Email sign-up",
        "邮箱 / 用户名" to "Email / Username",
        "请输入注册邮箱或用户名" to "Enter your email or username",
        "忘记密码？邮箱验证码重置" to "Forgot password? Reset via email code",
        "用于接收验证码，如 name@qq.com" to "For verification code, e.g. name@example.com",
        "昵称 *" to "Nickname *",
        "确认密码" to "Confirm password",
        "请再次输入密码" to "Re-enter password",
        "BOM / INVENTORY · 云端版" to "BOM / INVENTORY · Cloud",
        "应用更新" to "App update",
        "正在下载更新" to "Downloading update",
        "无法启动安装程序，请检查系统是否允许安装未知来源应用" to
            "Cannot start installer; allow installing from unknown sources",
        "暂无已上传版本，是否现在上传？" to "No versions uploaded. Upload now?",
        "强制更新" to "Force update",
        "上传后立即激活" to "Activate after upload",
        "APK 文件" to "APK file",
        "发现新版本" to "New version found",
        "已是最新版本" to "Already up to date",
        "当前版本" to "Current version",
        "该版本为强制更新" to "This is a forced update",
        "已是当前激活版本" to "is already active",
        "扫描料盒二维码 / 条形码" to "Scan bin QR / barcode",
        "确认归档" to "Confirm archive",
        "确认删除" to "Confirm delete",
        "确认退出当前账号？" to "Sign out of the current account?",
        "已新增元器件" to "Component added",
        "已保存修改" to "Changes saved",
        "编辑元器件（已载入档案）" to "Edit component (record loaded)",
        "编辑元器件" to "Edit component",
        "新增元器件" to "Add component",
        "归档元器件" to "Archive component",
        "提示：型号 / 库位输入时会联想已有元器件，点击结果可载入其档案并转为更新，避免重复新增。" to
            "Tip: model / location fields suggest existing components; tapping a result loads its record for update to avoid duplicates.",
        "已移出料盒" to "Removed from bin",
        "已放入" to "Added",
        "移出料盒" to "Remove from bin",
        "出入库调整" to "Stock adjustment",
        "确认调整库存" to "Confirm stock adjustment",
        "服务器地址" to "Server address",
        "填写后端地址，需包含 /api/，例如 https://example.com/api/" to
            "Backend URL, must include /api/, e.g. https://example.com/api/",
        "如 https://example.com/api/" to "e.g. https://example.com/api/",
        "服务器地址已保存，请重新登录" to "Server saved, please sign in again"
    )

    private val rules = listOf(
        Regex("^(\\d+) 种 · 在库 (\\d+)$") to "$1 types · $2 in stock",
        Regex("^(\\d+) 种元件$") to "$1 types",
        Regex("^(\\d+) 种$") to "$1 types",
        Regex("^· (\\d+) 项待处理$") to "· $1 to handle",
        Regex("^· 全部正常$") to "· all normal",
        Regex("^共 (\\d+) 条$") to "Total $1",
        Regex("^共 (\\d+) 项需要处理$") to "$1 items need attention",
        Regex("^共 (\\d+) 种 · 在库 (\\d+)$") to "$1 types · $2 in stock",
        Regex("^共 (\\d+) 种 · 在库 (\\d+)$") to "$1 types · $2 in stock",
        Regex("^料盒 (.+)$") to "Bin $1",
        Regex("^在库 (\\d+)$") to "In stock $1",
        Regex("^×\\s*(\\d+) 板$") to "×$1 boards",
        Regex("^(\\d+)s 后重发$") to "Resend in $1s",
        Regex("^已添加料盒 (.+)$") to "Bin $1 added",
        Regex("^已放入 (\\d+) 种元器件到 (.+)$") to "Added $1 components to $2",
        Regex("^已从 (.+) 移出 (\\d+) 种元器件$") to "Removed $2 components from $1",
        Regex("^调整成功，现库存 (\\d+)$") to "Adjusted. Current stock $1",
        Regex("^导入完成：(\\d+) 项$") to "Import done: $1 items",
        Regex("^BOM 导入成功：(\\d+) 项$") to "BOM imported: $1 items",
        Regex("^采购表导入成功：(\\d+) 项（待确认入库）$") to "Purchase list imported: $1 items (pending stock-in)",
        Regex("^已选择采购表：(.+)$") to "Purchase list selected: $1",
        Regex("^已激活 v(.+)$") to "Activated v$1",
        Regex("^已删除 v(.+)$") to "Deleted v$1",
        Regex("^已是最新版本 v(.+)$") to "Already up to date (v$1)",
        Regex("^当前版本 v(.+)$") to "Current version v$1",
        Regex("^v(.+) 已是当前激活版本$") to "v$1 is already active",
        Regex("^邮箱已换绑为 (.+)$") to "Email changed to $1",
        Regex("^结余 (\\d+)$") to "Balance $1",
        Regex("^位号 (.+)$") to "Designator $1",
        Regex("^服务器：(.+)$") to "Server: $1",
        Regex("^库位 (.+)$") to "Location $1",
        Regex("^(\\d+) 种元器件$") to "$1 components",
        Regex("^已归档 (.+)$") to "Archived $1",
        Regex("^已恢复 (.+)$") to "Restored $1",
        Regex("^正在查询 (.+) …$") to "Querying $1 …",
        Regex("^元器\u4ef6库存信息\\.csv$") to "component-inventory.csv"
    )

    fun init(context: Context) {
        isEnglish = prefs(context).getString(KEY, "zh") == "en"
    }

    /** 切换语言并持久化，返回是否已切换为英文。 */
    fun toggle(context: Context): Boolean {
        isEnglish = !isEnglish
        prefs(context).edit().putString(KEY, if (isEnglish) "en" else "zh").apply()
        return isEnglish
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun tr(raw: String?): String? {
        if (!isEnglish) return raw
        val text = raw ?: return raw
        if (text.isBlank()) return text
        val trimmed = text.trim()
        dict[trimmed]?.let { return text.replace(trimmed, it) }
        for ((regex, replacement) in rules) {
            if (regex.matches(trimmed)) {
                return text.replace(trimmed, regex.replace(trimmed, replacement))
            }
        }
        return text
    }

    fun apply(root: View?) {
        if (!isEnglish || root == null) return
        if (root is TextView) {
            val current = (root.text ?: "").toString()
            var original = textOriginals[root]
            if (original == null) {
                original = current
                textOriginals[root] = original
            } else {
                val translatedOriginal = tr(original) ?: original
                if (current != translatedOriginal) {
                    original = current
                    textOriginals[root] = current
                }
            }
            val target = (tr(textOriginals[root]) ?: current).toString()
            if (current != target) root.text = target

            if (root is EditText) {
                val hint = root.hint?.toString() ?: ""
                if (hint.isNotBlank()) {
                    var hintOriginal = hintOriginals[root]
                    if (hintOriginal == null) {
                        hintOriginal = hint
                        hintOriginals[root] = hint
                    } else {
                        val translatedHint = tr(hintOriginal) ?: hintOriginal
                        if (hint != translatedHint) {
                            hintOriginals[root] = hint
                        }
                    }
                    val hintTarget = tr(hintOriginals[root]) ?: hint
                    if (hint != hintTarget) root.hint = hintTarget
                }
            }
        }
        if (root is ViewGroup) {
            for (index in 0 until root.childCount) {
                apply(root.getChildAt(index))
            }
        }
    }
}
