/* ELEM·库 前端国际化（中 / 英）
 * 通过“原文替换”方式工作：不改动 app.js 的渲染逻辑，
 * 对 DOM 文本节点与 placeholder/title 属性按词典或规则翻译。
 * 用户数据（型号、料盒名、供应商名等）不会命中词典，保持原样。
 */
(() => {
  const STORAGE_KEY = "elem-lang";

  const DICT = {
    // ===== 通用动作 =====
    "取消": "Cancel",
    "刷新": "Refresh",
    "删除": "Delete",
    "确认": "Confirm",
    "关闭": "Close",
    "保存": "Save",
    "编辑": "Edit",
    "恢复": "Restore",
    "归档": "Archive",
    "移除": "Remove",
    "移出": "Remove",
    "打开": "Open",
    "复制": "Copy",
    "重置密码": "Reset password",
    "查看全部 →": "View all →",
    "打开料盒布局 →": "Open bin layout →",

    // ===== 字段与列 =====
    "型号": "Model",
    "封装": "Footprint",
    "位号": "Designator",
    "状态": "Status",
    "分类": "Category",
    "库存": "Stock",
    "库位": "Location",
    "备注": "Notes",
    "操作": "Actions",
    "总计": "Total",
    "条目": "Item",
    "单价": "Unit price",
    "单价 ¥": "Price ¥",
    "单价（¥）": "Unit Price (¥)",
    "采购数量": "Purchase qty",
    "需求合计": "Total needed",
    "库存剩余": "Stock left",
    "单板用量": "Qty / board",
    "建议采购": "Suggested purchase",
    "建议采购总量": "Suggested total purchase",
    "采购总量": "Purchase total",
    "目标库存": "Target stock",
    "入库 / 出库": "In / Out",
    "出入库": "In / Out",
    "调整": "Adjust",
    "维护": "Maintained by",
    "链接": "Link",
    "供应商": "Supplier",
    "商品类型": "Product type",
    "主要商品类型": "Main product types",

    // ===== 状态 =====
    "管理员": "Admin",
    "普通用户": "User",
    "正常": "Normal",
    "缺货": "Out of stock",
    "需补货": "Low stock",
    "空置": "Empty",
    "在库": "In stock",
    "已归档": "Archived",
    "已恢复": "Restored",
    "未分类": "Uncategorized",
    "未绑定": "Not bound",
    "已启用": "Active",
    "待审批": "Pending",
    "已停用": "Disabled",
    "全部正常": "All normal",
    "充足": "Sufficient",
    "库存够用": "Stock sufficient",
    "需采购": "To purchase",
    "采购缺失": "Missing in purchase",
    "采购不足": "Purchase insufficient",
    "库存不足": "Stock insufficient",
    "额外采购": "Extra purchase",
    "采购差额": "Purchase difference",
    "库存差额": "Stock difference",
    "已匹配": "Matched",
    "已配对": "Matched",
    "待配对": "Pending match",
    "未匹配": "Unmatched",
    "当前配对": "Current match",
    "当前选用": "Selected",
    "已选用": "Selected",
    "选用": "Select",
    "· 已入库": "· In stock",
    "· 未上架": "· Not shelved",
    "· 尚未使用": "· Never used",
    "（已激活）": "(active)",
    "项待处理": "to handle",

    // ===== 导航 / 标题 =====
    "仪表盘": "Dashboard",
    "元器件库": "Components",
    "料盒布局": "Bins",
    "库存预警": "Low stock",
    "BOM 管理": "BOM",
    "供应商管理": "Suppliers",
    "出入库记录": "Stock log",
    "设置与权限": "Settings",
    "总览": "Overview",
    "记录": "Logs",
    "系统": "System",
    "未登录": "Not signed in",
    "菜单": "Menu",
    "实时掌握物料库存与健康度": "Real-time inventory and health overview",
    "全部物料档案与在库数量": "All component records and stock",
    "按库位归集的实物收纳盒视图": "Physical bins grouped by location",
    "缺货条目": "Out-of-stock items",
    "BOM / 采购表与库存核对、扣库": "BOM / purchase vs inventory, deduction",
    "常用供应商名录、商品类型与采购链接": "Supplier directory, product types and links",
    "最近入库出库流水": "Recent stock movements",
    "账号、用户审批与系统信息": "Account, user approvals and system info",

    // ===== 登录 / 注册 =====
    "登录": "Sign in",
    "注册": "Sign up",
    "密码": "Password",
    "注册邮箱": "Email",
    "邮箱 / 用户名": "Email / Username",
    "请输入注册邮箱或用户名": "Enter your email or username",
    "请输入密码": "Enter your password",
    "忘记密码？使用邮箱验证码重置": "Forgot password? Reset via email code",
    "用于接收验证码，如 name@qq.com": "For verification code, e.g. name@example.com",
    "昵称 *": "Nickname *",
    "确认密码": "Confirm password",
    "请再次输入密码": "Re-enter password",
    "注册账号": "Create account",
    "6 位验证码": "6-digit code",
    "发送验证码": "Send code",
    "请输入昵称": "Please enter a nickname",
    "至少 6 位": "At least 6 characters",
    "请输入邮箱验证码": "Please enter the email code",
    "请输入正确的邮箱地址": "Enter a valid email address",
    "发送中…": "Sending…",
    "验证码已发送": "Code sent",
    "请输入注册邮箱": "Please enter your email",
    "密码至少 6 位": "Password must be at least 6 characters",
    "两次输入的密码不一致": "Passwords do not match",
    "请填写邮箱和验证码": "Please fill in email and code",
    "新密码至少 6 位": "New password must be at least 6 characters",
    "密码已重置，请使用新密码登录": "Password reset. Please sign in with the new password",
    "退出登录": "Sign out",
    "确认退出当前账号？": "Sign out of the current account?",
    "已退出登录": "Signed out",
    "登录已过期，请重新登录": "Session expired, please sign in again",

    // ===== 顶栏 / 仪表盘 =====
    "扫码 / 输入料盒码，如 A-01-01": "Scan / enter bin code, e.g. A-01-01",
    "查询": "Search",
    "搜索型号 / 封装 / 位号 / 库位…": "Search model / footprint / designator / location…",
    "切换深色 / 亮色主题": "Toggle dark / light theme",
    "◫ 物料品类总数": "◫ Component types",
    "已建档器件种类": "Catalogued component types",
    "▦ 当前库存总量": "▦ Total stock",
    "全部库位在库件数": "Total pieces in all bins",
    "▤ 料盒数量": "▤ Bins",
    "已归集的": "Grouped",
    "收纳料盒": "storage bins",
    "⊘ 缺货条目": "⊘ Out of stock",
    "库存为 0，": "Zero stock,",
    "立即采购": "buy now",
    "分类库存分布": "Stock by category",
    "按类别统计在库数量": "In-stock quantity by category",
    "重点预警清单": "Key alerts",
    "料盒概览": "Bin overview",
    "绿=正常 黄=需补货 红=缺货 灰=空置": "Green=normal yellow=low red=out grey=empty",
    "暂无分类数据": "No category data",
    "✅ 库存健康，暂无预警": "✅ Stock healthy, no alerts",
    "✅ 全部库存充足": "✅ All stock sufficient",
    "尚未设置料盒库位": "No bins configured",
    "暂无料盒": "No bins",

    // ===== 元器件库 =====
    "型号 / 封装 / 库位": "Model / footprint / location",
    "全部状态": "All statuses",
    "全部分类": "All categories",
    "按型号": "By model",
    "按封装": "By footprint",
    "库存升序": "Stock ascending",
    "库存降序": "Stock descending",
    "显示已归档": "Show archived",
    "导出 CSV": "Export CSV",
    "导出彩色 XLSX": "Export colored XLSX",
    "导入 CSV": "Import CSV",
    "＋ 新增元器件": "＋ Add component",
    "共 0 条": "0 items",
    "库存价值（估算）：": "Inventory value (est.):",
    "没有匹配的元器件": "No matching components",
    "没有匹配的元器件，可直接新建": "No match — you can create a new one",
    "导出需采购 CSV": "Export purchase CSV",
    "需采购器件清单.csv": "purchase-list.csv",
    "已导出需采购器件清单": "Purchase list exported",

    // ===== 料盒 =====
    "按库位归集到收纳料盒；点击盒子查看盒内元件与二维码标签。": "Components grouped into bins by location; click a bin to view its parts and QR label.",
    "搜索料盒码 / 名称": "Search bin code / name",
    "打印标签": "Print labels",
    "批量放入": "Bulk put in",
    "批量移除": "Bulk remove",
    "＋ 新增料盒": "＋ Add bin",
    "盒内元件": "Components in bin",
    "查看二维码": "View QR code",
    "盒内暂无元件": "No components in this bin",
    "该料盒暂无元件": "This bin has no components",
    "— 空置，可放入物料 —": "— Empty, ready for parts —",
    "扫码内容即料盒码，可在网页或安卓端直接查询。": "The QR code contains the bin code; query it on web or Android.",
    "料盒详情": "Bin details",
    "选择料盒": "Select bin",
    "批量移除元件": "Remove components",
    "放入": "Put in",
    "移出": "Remove",
    "勾选要放入该料盒的元器件；已在料盒中的不重复显示。": "Select components to put into this bin; items already inside are hidden.",
    "勾选要从该料盒移出的元器件。": "Select components to remove from this bin.",
    "该料盒暂无可移出的元件": "No components to remove from this bin",
    "没有可放入的元器件": "No components available to put in",
    "请选择料盒": "Please select a bin",
    "请勾选元器件": "Please select components",
    "移出料盒": "Remove from bin",
    "已移出料盒": "Removed from bin",
    "搜索型号 / 封装 / 分类 / 当前库位": "Search model / footprint / category / location",
    "全选当前筛选结果": "Select all filtered",
    "暂无料盒，请先新增料盒": "No bins yet. Please add a bin first",
    "暂无可打印的料盒": "No bins to print",
    "浏览器拦截了打印窗口": "The browser blocked the print window",
    "料盒码，如 A-02-01": "Bin code, e.g. A-02-01",
    "名称（可选）": "Name (optional)",
    "改名": "Rename",
    "来自器件库位": "From component location",
    "请输入料盒码": "Please enter a bin code",
    "料盒已创建": "Bin created",
    "删除料盒": "Delete bin",
    "仅当料盒内没有元器件时可删除，确认继续？": "Only bins without components can be deleted. Continue?",
    "料盒已删除": "Bin deleted",
    "请输入新的料盒名称": "Enter a new bin name",
    "请注意：已移出的元件仍保留在库存中": "Note: removed components stay in inventory",

    // ===== 预警 =====
    "仅展示库存不足或缺货的条目，可直接补货出入库。": "Shows low-stock or out-of-stock items; adjust stock directly.",
    "暂无记录": "No records",
    "暂无出入库记录": "No stock records",
    "加载中…": "Loading…",
    "无数据": "No data",

    // ===== 元器件弹窗 =====
    "新增元器件": "Add component",
    "编辑元器件": "Edit component",
    "编辑元器件（已载入档案）": "Edit component (record loaded)",
    "已载入已有元器件，保存将更新该档案": "Existing component loaded; saving will update this record",
    "型号 *": "Model *",
    "如 10K / STM32F405RGT6": "e.g. 10K / STM32F405RGT6",
    "如 R0603": "e.g. R0603",
    "位号（逗号分隔）": "Designator (comma separated)",
    "电阻 / 电容 / 芯片…": "Resistor / Capacitor / IC…",
    "库位 / 料盒码": "Location / bin code",
    "如 A-01-01": "e.g. A-01-01",
    "备注、链接等": "Notes, links, etc.",
    "提示：型号 / 库位输入时会联想已有元器件，点击结果可直接载入其信息并转为更新该档案，避免重复新增。": "Tip: model / location fields suggest existing components. Clicking a result loads it and switches to updating that record to avoid duplicates.",
    "新增元器件保存后可查看出入库记录": "Stock records appear after saving a new component",
    "型号不能为空": "Model is required",
    "已更新元器件": "Component updated",
    "已新增元器件": "Component added",
    "归档元器件": "Archive component",
    "确认归档": "Confirm archive",
    "出入库调整": "Stock adjustment",
    "变动数量（正数入库，负数出库）*": "Quantity (positive in, negative out) *",
    "原因": "Reason",
    "手动入库": "Manual stock-in",
    "手动出库": "Manual stock-out",
    "请输入非零变动数量": "Enter a non-zero quantity",
    "确认调整库存": "Confirm stock adjustment",
    "调整成功，现库存": "Adjusted. Current stock",

    // ===== 导入 =====
    "导入 CSV 初始化库存": "Import CSV to initialize inventory",
    "支持本系统导出的 CSV；可先下载模板，按列填写后导入。": "Supports CSV exported by this system; download the template, fill in columns, then import.",
    "下载模板": "Download template",
    "选择文件": "Select file",
    "导入方式": "Import mode",
    "合并更新（按型号+封装更新/新增）": "Merge (update/add by model+footprint)",
    "覆盖初始化（清空当前台账后导入）": "Replace (clear ledger, then import)",
    "请选择 CSV 文件": "Please select a CSV file",
    "覆盖初始化库存": "Replace inventory",
    "合并导入库存": "Merge inventory",
    "将清空当前库存台账后用 CSV 重建（历史流水保留）。确认继续？": "This clears the current inventory ledger and rebuilds from CSV (history is kept). Continue?",
    "按型号+封装更新或新增，库存以 CSV 数值为准。确认继续？": "Update or add by model+footprint; stock values come from the CSV. Continue?",
    "导入记录": "Import history",
    "暂无导入记录": "No import records",

    // ===== BOM / 采购 =====
    "导入 BOM / 采购表": "Import BOM / purchase list",
    "上传后选择文件类型再处理": "Upload, then choose the file type",
    "文件": "File",
    "项目名称 *": "Project name *",
    "必填，如 加热台控制器 V1.1": "Required, e.g. Heater controller V1.1",
    "剔除 Test-Point（仅 PCB BOM 生效）": "Exclude Test-Points (PCB BOM only)",
    "强制重新导入": "Force re-import",
    "导入文件": "Import file",
    "采购表导入后不会直接增加库存，需要先配对确认。": "Purchase lists do not change stock directly; please confirm matching first.",
    "历史文件": "History",
    "每个账号仅能看到自己的批次": "Each account only sees its own batches",
    "采购表配对预览": "Purchase matching preview",
    "对比结果": "Comparison result",
    "先导入 BOM，再进行库存对比或采购核对": "Import a BOM first, then compare with stock or purchase list",
    "BOM ↔ 库存对比": "BOM ↔ Stock",
    "BOM ↔ 采购对比": "BOM ↔ Purchase",
    "请选择文件类型": "Select file type",
    "请选择刚上传文件的类型，再进行后续处理。": "Choose the type of the uploaded file before processing.",
    "PCB 器件表（BOM）": "PCB BOM",
    "采购表": "Purchase list",
    "配对库存器件": "Match inventory component",
    "编辑型号并模糊搜索库存，如 AMS1117-3.3": "Edit model and fuzzy-search stock, e.g. AMS1117-3.3",
    "清除配对": "Clear match",
    "已清除配对": "Match cleared",
    "请确认": "Please confirm",
    "没有匹配的库存器件，换个关键词试试。": "No matching inventory components. Try another keyword.",
    "点击型号可配对库存": "Click a model to match inventory",
    "请先选择 PCB BOM 或采购表文件，再使用对应功能": "Select a PCB BOM or purchase file first",
    "请选择文件后执行对应操作": "Select a file before running this action",
    "删除批次": "Delete batch",
    "删除后该文件记录不可恢复（不影响已入库库存），确认删除？": "This removes the file record permanently (stock is unaffected). Delete?",
    "已删除该批次": "Batch deleted",
    "请选择 .xlsx / .xlsm 文件": "Please select an .xlsx / .xlsm file",
    "请填写项目名称": "Please enter a project name",
    "该采购表没有可入库的条目": "This purchase list has no items to stock in",
    "点击型号配对库存器件": "Click a model to match an inventory component",
    "请先选择并预览采购表": "Select and preview a purchase list first",
    "该采购表已确认入库": "This purchase list has already been stocked in",
    "，未配对型号将自动新建库存": "; unmatched models will create new records",
    "，未配对型号会跳过": "; unmatched models will be skipped",
    "确认入库": "Confirm stock-in",
    "确认扣库": "Confirm deduction",
    "板数": "Boards",

    // ===== 流水 =====
    "出入库流水": "Stock movements",
    "最近 300 条操作记录，可按操作用户筛选": "Latest 300 records, filterable by user",
    "全部用户": "All users",

    // ===== 供应商 =====
    "搜索供应商 / 商品类型 / 备注": "Search supplier / product type / notes",
    "＋ 新增供应商": "＋ Add supplier",
    "全部商品类型": "All product types",
    "共 0 家供应商": "0 suppliers",
    "除备注外均为必填项；链接可直接点击打开": "All fields except notes are required; links open directly",
    "供应商名称 *": "Supplier name *",
    "主要商品类型 *": "Main product types *",
    "多个用逗号分隔，如 电阻, 电容, 芯片": "Comma separated, e.g. resistors, capacitors, ICs",
    "链接 *": "Link *",
    "如 https://www.szlcsc.com": "e.g. https://www.szlcsc.com",
    "选填，如 交期、起订量、联系人": "Optional, e.g. lead time, MOQ, contact",
    "名称、商品类型、链接为必填；链接保存后自动补全 https:// 并可直接点击访问。": "Name, product types and link are required; https:// is added automatically.",
    "没有匹配的供应商": "No matching suppliers",
    "暂无供应商，点击右上角新增": "No suppliers yet. Add one from the top right.",
    "复制链接": "Copy link",
    "打开链接": "Open link",
    "编辑供应商": "Edit supplier",
    "供应商名称不能为空": "Supplier name is required",
    "主要商品类型不能为空": "Product types are required",
    "链接不能为空": "Link is required",
    "已更新供应商": "Supplier updated",
    "已新增供应商": "Supplier added",
    "归档供应商": "Archive supplier",
    "链接已复制": "Link copied",

    // ===== 设置 / 用户 =====
    "账号信息": "Account",
    "用户名：": "Username: ",
    "｜ 邮箱：": " | Email: ",
    "｜ 角色：": " | Role: ",
    "如需修改密码，请退出后使用登录页“忘记密码”通过邮箱验证码重置。": "To change your password, sign out and use “Forgot password” on the sign-in page.",
    "AI 授权码": "AI access codes",
    "第三方调用凭据，可新增、删除": "Third-party credentials; add or delete",
    "新增授权码": "Add code",
    "新增 AI 授权码": "Add AI access code",
    "授权码等同于账号身份，请妥善保管；不再使用时请删除。": "An access code equals your account identity. Keep it safe and delete it when unused.",
    "备注名称": "Label",
    "备注名称（可选）": "Label (optional)",
    "生成授权码": "Generate code",
    "还没有授权码，点击右上角“新增授权码”生成。": "No access codes yet. Click “Add code” at the top right.",
    "复制授权码": "Copy code",
    "复制测试地址": "Copy test URL",
    "X-AI-Code: 授权码": "X-AI-Code: your code",
    "，或查询参数": ", or query param",
    "?code=授权码": "?code=your code",
    "授权码已生成并复制": "Access code generated and copied",
    "授权码已生成": "Access code generated",
    "删除授权码": "Delete access code",
    "已删除授权码": "Access code deleted",
    "授权码已复制": "Access code copied",
    "测试地址已复制": "Test URL copied",
    "复制失败，请手动复制": "Copy failed, please copy manually",
    "安卓 App": "Android App",
    "下载当前发布的正式版 APK": "Download the current release APK",
    "正在获取最新版本…": "Fetching the latest version…",
    "下载 APK": "Download APK",
    "当前版本": "Current version",
    "管理员暂未发布 APK": "No APK has been released yet",
    "暂无可下载的 APK": "No APK available for download",
    "APK 已开始下载": "APK download started",
    "用户审批与权限": "User approvals & roles",
    "待审批账号需管理员通过后才能登录": "Pending accounts must be approved by an admin",
    "通过": "Approve",
    "启用": "Enable",
    "停用": "Disable",
    "停用账号": "Disable account",
    "停用后该账号将无法登录，确认继续？": "This account will not be able to sign in. Continue?",
    "请输入新密码（至少 6 位）": "Enter a new password (at least 6 characters)",
    "操作成功": "Done",
    "角色已更新": "Role updated",
    "暂无用户": "No users",
    "料盒管理": "Bin management",
    "APK 版本管理": "APK versions",
    "上传并激活后，App 检查更新时会收到": "After uploading and activating, the app will receive it on update check",
    "版本号，如 1.3": "Version, e.g. 1.3",
    "更新说明（可选）": "Changelog (optional)",
    "APK 文件": "APK file",
    "强制更新": "Force update",
    "上传后立即激活": "Activate after upload",
    "上传 APK": "Upload APK",
    "激活": "Activate",
    "已激活该版本": "Version activated",
    "删除 APK": "Delete APK",
    "删除后该版本不可恢复，确认删除？": "This version cannot be recovered. Delete?",
    "已删除该版本": "Version deleted",
    "暂无 APK 版本，请上传": "No APK versions yet. Please upload.",
    "请选择 .apk 文件": "Please select an .apk file",
    "请填写版本号": "Please enter a version",
    "库存回溯": "Inventory snapshots",
    "每日 0 点自动保存一次库存快照": "A snapshot is saved automatically at 00:00 daily",
    "立即快照": "Snapshot now",
    "回溯": "Restore",
    "回溯库存": "Restore inventory",
    "确认回溯": "Confirm restore",
    "暂无快照，点击“立即快照”生成": "No snapshots yet. Click “Snapshot now”.",
    "已保存快照": "Snapshot saved",
    "系统信息": "System info",
    "接口地址：": "API base: ",
    "料盒二维码内容即料盒码（如": "The QR code contains the bin code (e.g.",
    "），安卓端扫码或手输均可查询。": "); scan or type it in the Android app.",
    "数据接口文档见项目": "API docs: ",

    // ===== 换绑邮箱 / 找回密码 =====
    "邮箱找回密码": "Reset password via email",
    "输入注册邮箱获取验证码，验证通过后可直接设置新密码。": "Enter your registered email to get a code, then set a new password.",
    "新密码": "New password",
    "换绑邮箱": "Change email",
    "输入新邮箱获取验证码，验证通过后立即换绑；之后可用新邮箱登录或找回密码。": "Enter a new email to get a code; the change takes effect immediately.",
    "新邮箱": "New email",
    "确认换绑": "Confirm change",
    "请输入新邮箱": "Please enter the new email",
    "邮箱格式不正确": "Invalid email format",
    "邮箱已换绑": "Email updated",
    "当前亮色主题，点击切换到深色": "Light theme; click for dark",
    "当前深色主题，点击切换到亮色": "Dark theme; click for light",
    "请输入或扫描料盒码": "Enter or scan a bin code",
    "请输入新邮箱验证码": "Please enter the code sent to the new email",
    "请输入邮箱和验证码": "Please enter email and code",
  };

  // 含变量的文案：按正则匹配
  const RULES = [
    [/^共 (\d+) 条$/, "Total $1"],
    [/^共 (\d+) 家供应商$/, "$1 suppliers"],
    [/^共 (\d+) 种$/, "$1 types"],
    [/^共 (\d+) 种 · 在库 (\d+) · (\d+) 项待处理$/, "$1 types · $2 in stock · $3 to handle"],
    [/^共 (\d+) 种 · 在库 (\d+) · 全部正常$/, "$1 types · $2 in stock · all normal"],
    [/^共 (\d+) 种 · 在库 (\d+)$/, "$1 types · $2 in stock"],
    [/^(\d+) 种元件 \/ 在库 (\d+)$/, "$1 types / $2 in stock"],
    [/^(\d+) 种元件$/, "$1 types"],
    [/^(\d+) 种$/, "$1 types"],
    [/^在库 (\d+) · 当前 (.+)$/, "In stock $1 · Current $2"],
    [/^在库 (\d+)$/, "In stock $1"],
    [/^· 在库 (\d+) · (.+)$/, "· In stock $1 · $2"],
    [/^· 在库 (\d+)$/, "· In stock $1"],
    [/^库存 (\d+) · 当前 (.+)$/, "Stock $1 · Current $2"],
    [/^库存 (\d+)$/, "Stock $1"],
    [/^(.+) · 库存 (\d+) · 当前 (.+)$/, "$1 · Stock $2 · Current $3"],
    [/^(.+) · 库存 (\d+) · 库位 (.+)$/, "$1 · Stock $2 · Bin $3"],
    [/^(.+) · 库存 (\d+) · 未上架$/, "$1 · Stock $2 · Not shelved"],
    [/^(.+) · 库存 (\d+)$/, "$1 · Stock $2"],
    [/^余 (\d+)$/, "Left $1"],
    [/^(\d+) 项$/, "$1 items"],
    [/^(\d+)s 后重发$/, "Resend in $1s"],
    [/^(\d+) 秒后重发$/, "Resend in $1s"],
    [/^已放入 (\d+) 种元器件到 (.+)$/, "Added $1 components to $2"],
    [/^已从 (.+) 移出 (\d+) 种元器件$/, "Removed $2 components from $1"],
    [/^调整成功，现库存 (\d+)$/, "Adjusted. Current stock $1"],
    [/^导入完成：新增 (\d+) 项，更新 (\d+) 项$/, "Import done: $1 added, $2 updated"],
    [/^已保存快照（(\d+) 项）$/, "Snapshot saved ($1 items)"],
    [/^(.+) 快照$/, "Snapshot $1"],
    [/^料盒标签 (.+)$/, "Bin label $1"],
    [/^二维码 (.+)$/, "QR code $1"],
    [/^料盒 (.+)$/, "Bin $1"],
    [/^(.+) · (\d+) 种$/, "$1 · $2 types"],
    [/^(.+) · (.+) · (\d+) 项$/, "$1 · $2 · $3 items"],
    [/^(.+) · 创建 (.+)$/, "$1 · Created $2"],
    [/^(.+) · 最近使用 (.+)$/, "$1 · Last used $2"],
    [/^创建 (.+) · 尚未使用$/, "Created $1 · Never used"],
    [/^共 (\d+) 条$/, "Total $1"],
    [/^版本 (.+)$/, "Version $1"],
    [/^(.+) 前$/, "$1 ago"],
  ];

  const originals = new WeakMap();
  const attrOriginals = new WeakMap();
  const TEXT_ATTRS = ["placeholder", "title", "aria-label"];
  const SKIP_TAGS = new Set(["SCRIPT", "STYLE", "TEXTAREA", "CODE", "PRE"]);
  let lang = "zh";
  try {
    lang = localStorage.getItem(STORAGE_KEY) === "en" ? "en" : "zh";
  } catch (e) {
    lang = "zh";
  }

  function translateCore(text) {
    if (lang !== "en") return text;
    const dict = DICT[text];
    if (dict) return dict;
    for (const [re, repl] of RULES) {
      if (re.test(text)) return text.replace(re, repl);
    }
    return text;
  }

  function translatePreservingSpace(raw) {
    const match = /^(\s*)([\s\S]*?)(\s*)$/.exec(raw);
    if (!match) return raw;
    return match[1] + translateCore(match[2]) + match[3];
  }

  function handleTextNode(node) {
    const raw = node.nodeValue;
    if (!raw || !raw.trim()) return;
    const parent = node.parentElement;
    if (parent && SKIP_TAGS.has(parent.tagName)) return;
    let record = originals.get(node);
    if (!record) {
      record = { zh: raw, out: raw };
      originals.set(node, record);
    } else if (raw !== record.out) {
      // 应用自身更新了文本（非我们写入的译文）
      record.zh = raw;
      record.out = raw;
    }
    const target = translatePreservingSpace(record.zh);
    record.out = target;
    if (raw !== target) node.nodeValue = target;
  }

  function handleElementAttributes(el) {
    if (!el.getAttribute) return;
    let map = attrOriginals.get(el);
    if (!map) {
      map = {};
      attrOriginals.set(el, map);
    }
    TEXT_ATTRS.forEach((attr) => {
      const value = el.getAttribute(attr);
      if (!value || !value.trim()) return;
      let record = map[attr];
      if (!record) {
        record = { zh: value, out: value };
        map[attr] = record;
      } else if (value !== record.out) {
        record.zh = value;
        record.out = value;
      }
      const target = translatePreservingSpace(record.zh);
      record.out = target;
      if (value !== target) el.setAttribute(attr, target);
    });
  }

  function walk(root) {
    if (!root) return;
    if (root.nodeType === Node.TEXT_NODE) {
      handleTextNode(root);
      return;
    }
    if (root.nodeType !== Node.ELEMENT_NODE) return;
    if (SKIP_TAGS.has(root.tagName)) return;
    handleElementAttributes(root);
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    let current = walker.nextNode();
    while (current) {
      if (current.nodeType === Node.TEXT_NODE) handleTextNode(current);
      else if (current.nodeType === Node.ELEMENT_NODE) {
        if (SKIP_TAGS.has(current.tagName)) {
          current = walker.nextSibling();
          continue;
        }
        handleElementAttributes(current);
      }
      current = walker.nextNode();
    }
  }

  function updateToggle() {
    const btn = document.getElementById("btnLangToggle");
    if (!btn) return;
    btn.textContent = lang === "en" ? "中" : "EN";
    btn.title = lang === "en" ? "Switch to Chinese" : "切换为英文";
  }

  function setLang(next) {
    lang = next === "en" ? "en" : "zh";
    try {
      localStorage.setItem(STORAGE_KEY, lang);
    } catch (e) {
      /* ignore */
    }
    document.documentElement.lang = lang === "en" ? "en" : "zh-CN";
    walk(document.body);
    updateToggle();
  }

  function startObserver() {
    const observer = new MutationObserver((mutations) => {
      mutations.forEach((mutation) => {
        if (mutation.type === "characterData") {
          handleTextNode(mutation.target);
          return;
        }
        mutation.addedNodes.forEach((node) => walk(node));
        if (mutation.type === "attributes" && mutation.target) {
          handleElementAttributes(mutation.target);
        }
      });
    });
    observer.observe(document.body, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: TEXT_ATTRS,
    });
  }

  function init() {
    document.documentElement.lang = lang === "en" ? "en" : "zh-CN";
    if (lang === "en") walk(document.body);
    updateToggle();
    startObserver();
    const btn = document.getElementById("btnLangToggle");
    if (btn) {
      btn.addEventListener("click", () => setLang(lang === "en" ? "zh" : "en"));
    }
  }

  window.ElemI18n = { setLang, translate: translateCore, get lang() { return lang; } };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
