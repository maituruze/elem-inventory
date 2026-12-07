/* ELEM·库 云端前端主逻辑 */
(() => {
  const $ = (sel) => document.querySelector(sel);
  const $$ = (sel) => [...document.querySelectorAll(sel)];

  const STATUS_TEXT = { good: "正常", warn: "正常", bad: "缺货" };
  const TITLES = {
    dashboard: ["仪表盘", "实时掌握物料库存与健康度"],
    inventory: ["元器件库", "全部物料档案与在库数量"],
    boxes: ["料盒布局", "按库位归集的实物收纳盒视图"],
    alerts: ["库存预警", "缺货条目"],
    bom: ["BOM 管理", "BOM / 采购表与库存核对、扣库"],
    suppliers: ["供应商管理", "常用供应商名录、商品类型与采购链接"],
    transactions: ["出入库记录", "最近入库出库流水"],
    settings: ["设置与权限", "账号、用户审批与系统信息"],
  };

  const state = {
    view: "dashboard",
    parts: [],
    bins: [],
    stats: null,
    transactions: [],
    users: [],
    editingId: null,
    adjustingPart: null,
    binDetail: null,
    currentBin: null,
    bomCompare: null,
    suppliers: [],
    supplierTypes: [],
    supplierEditingId: null,
    aiCodes: [],
  };

  let toastTimer = null;
  let clockTimer = null;
  let confirmResolve = null;

  // ---------------- 基础工具 ----------------
  function escapeHtml(value) {
    return String(value == null ? "" : value)
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;");
  }

  function toast(message, type = "ok") {
    const el = $("#toast");
    el.textContent = message;
    el.className = `toast show ${type}`;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      el.className = "toast";
    }, 2600);
  }

  function openMask(id) {
    const el = document.getElementById(id);
    if (el) el.classList.add("show");
  }

  function closeMask(id) {
    const el = document.getElementById(id);
    if (el) el.classList.remove("show");
  }

  function footprintStyle(value) {
    const text = String(value || "");
    let hash = 0;
    for (let i = 0; i < text.length; i += 1) hash = (hash * 31 + text.charCodeAt(i)) % 360;
    return `background:hsla(${hash},55%,55%,.16);color:hsl(${hash},70%,74%);border-color:hsla(${hash},55%,55%,.38)`;
  }

  function footprintTag(value) {
    return `<span class="fp-tag" style="${footprintStyle(value)}">${escapeHtml(value || "—")}</span>`;
  }

  function statusBadge(status) {
    const key = status || "good";
    return `<span class="status st-${key}">${STATUS_TEXT[key] || key}</span>`;
  }

  function money(value) {
    return `¥${Number(value || 0).toFixed(2)}`;
  }

  function askConfirm(title, text, okText = "确认", danger = false) {
    return new Promise((resolve) => {
      confirmResolve = resolve;
      $("#confirmTitle").textContent = title;
      $("#confirmText").textContent = text;
      const ok = $("#btnConfirmYes");
      ok.textContent = okText;
      ok.className = `btn ${danger ? "btn-danger" : "btn-primary"}`;
      openMask("confirmMask");
    });
  }

  function settleConfirm(result) {
    closeMask("confirmMask");
    const resolve = confirmResolve;
    confirmResolve = null;
    if (resolve) resolve(result);
  }

  // ---------------- 登录 / 注册 ----------------
  function showLogin(message = "", ok = false) {
    $("#appView").hidden = true;
    $("#loginView").hidden = false;
    $("#loginMsg").textContent = message;
    $("#loginMsg").className = `login-msg${ok ? " ok" : ""}`;
    Session.clear();
    if (clockTimer) clearInterval(clockTimer);
  }

  async function boot() {
    bindEvents();
    initTheme();
    if (!Session.token) {
      showLogin();
      return;
    }
    try {
      const data = await apiFetch("auth/me");
      enterApp(data.user);
    } catch (err) {
      showLogin(err.message);
    }
  }

  function enterApp(user) {
    $("#loginView").hidden = true;
    $("#appView").hidden = false;
    document.body.classList.toggle("is-admin", (user.role || "user") === "admin");
    $("#userName").textContent = user.displayName || user.username;
    $("#userRole").textContent = user.role === "admin" ? "管理员" : "普通用户";
    $("#userAvatar").textContent = (user.displayName || user.username || "U").slice(0, 2);
    $("#setUser").textContent = user.username;
    const setEmail = $("#setEmail");
    if (setEmail) setEmail.textContent = user.email || "未绑定";
    $("#setRole").textContent = user.role === "admin" ? "管理员" : "普通用户";
    $("#apiInfo").textContent = API_ROOT;
    startClock();
    refreshAll();
    switchView("dashboard");
    loadUsers();
  }

  function startClock() {
    const tick = () => {
      $("#clock").textContent = new Date().toLocaleTimeString("zh-CN", { hour12: false });
    };
    tick();
    if (clockTimer) clearInterval(clockTimer);
    clockTimer = setInterval(tick, 1000);
  }

  // ---------------- 导航 ----------------
  function switchView(view) {
    state.view = view;
    $$(".view").forEach((el) => el.classList.remove("active"));
    const target = document.getElementById(`view-${view}`);
    if (target) target.classList.add("active");
    $$(".nav-item").forEach((item) => item.classList.toggle("active", item.dataset.view === view));
    const [title, sub] = TITLES[view] || ["", ""];
    $("#topTitle").textContent = title;
    $("#topSub").textContent = sub;
    $("#sidebar").classList.remove("open");
    $("#sidebarMask").classList.remove("show");
    if (view === "settings") {
      loadUsers();
      loadImportHistory();
      renderBinManage();
      loadApkVersions();
      loadAppDownload();
      loadSnapshots();
      loadAiCodes();
    }
    if (view === "transactions") {
      loadTransactionUsers();
      loadTransactions();
    }
    if (view === "bom") {
      loadBatches();
    }
    if (view === "suppliers") {
      loadSuppliers();
    }
  }

  // ---------------- 数据加载 ----------------
  async function refreshAll() {
    try {
      await Promise.all([loadStats(), loadParts(), loadBins(), loadTransactions(), loadSuppliers()]);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function loadStats() {
    const data = await apiFetch("stats");
    state.stats = data;
    const stats = data.stats || {};
    $("#stTotal").textContent = stats.types || 0;
    $("#stStock").textContent = stats.stock || 0;
    $("#stWarn").textContent = stats.bins || 0;
    $("#stBad").textContent = stats.bad || 0;
    $("#navTotal").textContent = stats.types || 0;
    $("#navBox").textContent = stats.bins || 0;
    $("#navAlert").textContent = stats.bad || 0;
    renderDashboard(data);
  }

  async function loadParts() {
    const archived = $("#showArchived")?.checked ? "1" : "0";
    const data = await apiFetch(`parts?archived=${archived}`);
    state.parts = data.items || [];
    renderInventory();
    renderAlerts();
    fillCategoryOptions();
  }

  async function loadBins() {
    const data = await apiFetch("bins");
    state.bins = data.items || [];
    renderBoxes();
    renderBinManage();
  }

  async function loadTransactions() {
    const username = $("#txUserFilter")?.value || "";
    const query = username ? `?limit=300&username=${encodeURIComponent(username)}` : "?limit=300";
    const data = await apiFetch(`transactions${query}`);
    state.transactions = data.items || [];
    renderTransactions();
  }

  async function loadTransactionUsers() {
    try {
      const data = await apiFetch("transactions/users");
      const select = $("#txUserFilter");
      if (!select) return;
      const current = select.value;
      const users = data.items || [];
      select.innerHTML =
        `<option value="">全部用户</option>` +
        users
          .map((name) => `<option value="${escapeHtml(name)}">${escapeHtml(name)}</option>`)
          .join("");
      if (users.includes(current)) select.value = current;
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function loadUsers() {
    if (!Session.isAdmin()) return;
    try {
      const data = await apiFetch("users");
      state.users = data.items || [];
      renderUsers();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function loadImportHistory() {
    if (!Session.isAdmin()) return;
    try {
      const data = await apiFetch("import/batches");
      const container = $("#importHistory");
      if (!container) return;
      const items = data.items || [];
      container.innerHTML = items.length
        ? items
            .map(
              (item) => `<div class="user-row">
                <div class="u-main"><b>${escapeHtml(item.filename || "-")}</b>
                  <span>${escapeHtml(item.createdAt)} · ${escapeHtml(item.username)} · ${item.count} 项</span></div>
              </div>`
            )
            .join("")
        : `<p class="muted">暂无导入记录</p>`;
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- APK 下载 / 版本管理 ----------------
  async function loadAppDownload() {
    const info = $("#appDownloadInfo");
    const button = $("#btnDownloadApk");
    if (!info || !button) return;
    try {
      const data = await apiFetch("app/latest");
      const item = data.item || null;
      state.latestApk = item;
      if (!item) {
        info.textContent = "管理员暂未发布 APK";
        button.disabled = true;
        return;
      }
      const size = item.fileSize ? ` · ${(item.fileSize / 1024 / 1024).toFixed(1)} MB` : "";
      info.textContent =
        `最新版本 v${item.versionName}${size}` + (item.changelog ? ` · ${item.changelog}` : "");
      button.disabled = false;
    } catch (err) {
      info.textContent = err.message;
      button.disabled = true;
    }
  }

  async function downloadLatestApk() {
    const item = state.latestApk;
    if (!item) return toast("暂无可下载的 APK", true);
    try {
      const blob = await apiBlob(`app/download/${item.id}`);
      downloadBlob(blob, `ELEM-v${item.versionName}.apk`);
      toast("APK 已开始下载");
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function loadApkVersions() {
    if (!Session.isAdmin()) return;
    const container = $("#apkVersionList");
    if (!container) return;
    try {
      const data = await apiFetch("app/versions");
      const items = data.items || [];
      container.innerHTML = items.length
        ? items
            .map((item) => {
              const size = item.fileSize ? `${(item.fileSize / 1024 / 1024).toFixed(1)} MB` : "-";
              const state = item.active
                ? `<span class="badge ok">当前版本</span>`
                : `<button class="btn btn-sm" data-apk-activate="${item.id}">激活</button>`;
              const del = item.active ? "" : `<button class="btn btn-sm btn-danger" data-apk-delete="${item.id}">删除</button>`;
              return `<div class="user-row">
                <div class="u-main"><b>v${escapeHtml(item.versionName)} · code ${item.versionCode}</b>
                  <span>${escapeHtml(item.createdAt)} · ${size} · ${escapeHtml(item.uploadedBy || "-")}</span>
                  ${item.changelog ? `<span>${escapeHtml(item.changelog)}</span>` : ""}</div>
                <div class="act">${state}${del}</div>
              </div>`;
            })
            .join("")
        : `<p class="muted">暂无 APK 版本，请上传</p>`;
    } catch (err) {
      container.innerHTML = `<p class="muted">${escapeHtml(err.message)}</p>`;
    }
  }

  async function uploadApk() {
    const file = $("#apkFileInput")?.files?.[0];
    const version = $("#apkVersionInput").value.trim();
    if (!file) return toast("请选择 .apk 文件", true);
    if (!version) return toast("请填写版本号", true);
    const fd = new FormData();
    fd.append("file", file);
    fd.append("version", version);
    fd.append("changelog", $("#apkChangelogInput").value.trim());
    fd.append("force", $("#apkForceInput").checked ? "1" : "0");
    fd.append("activate", $("#apkActivateInput").checked ? "1" : "0");
    try {
      const data = await apiFetch("app/upload", { method: "POST", body: fd });
      toast(`APK 已上传：v${data.item.versionName}${data.item.active ? "（已激活）" : ""}`);
      $("#apkFileInput").value = "";
      $("#apkVersionInput").value = "";
      $("#apkChangelogInput").value = "";
      await loadApkVersions();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function activateApkVersion(id) {
    try {
      await apiFetch(`app/versions/${id}/activate`, { method: "POST" });
      toast("已激活该版本");
      await loadApkVersions();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function deleteApkVersion(id) {
    const ok = await askConfirm("删除 APK", "删除后该版本不可恢复，确认删除？", "删除", true);
    if (!ok) return;
    try {
      await apiFetch(`app/versions/${id}`, { method: "DELETE" });
      toast("已删除该版本");
      await loadApkVersions();
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 库存回溯 ----------------
  async function loadSnapshots() {
    if (!Session.isAdmin()) return;
    const container = $("#snapshotList");
    if (!container) return;
    try {
      const data = await apiFetch("snapshots");
      const items = data.items || [];
      container.innerHTML = items.length
        ? items
            .map(
              (item) => `<div class="user-row">
                <div class="u-main"><b>${escapeHtml(item.date)} 快照</b>
                  <span>${item.itemCount} 项 · 总库存 ${item.totalStock} · ${escapeHtml(item.createdAt)} · ${escapeHtml(item.createdBy || "system")}</span>
                  ${item.note ? `<span>${escapeHtml(item.note)}</span>` : ""}</div>
                <div class="act"><button class="btn btn-sm btn-danger" data-snapshot-restore="${item.id}" data-snapshot-date="${escapeHtml(item.date)}">回溯</button></div>
              </div>`
            )
            .join("")
        : `<p class="muted">暂无快照，点击“立即快照”生成</p>`;
    } catch (err) {
      container.innerHTML = `<p class="muted">${escapeHtml(err.message)}</p>`;
    }
  }

  async function createSnapshotNow() {
    try {
      const data = await apiFetch("snapshots", { method: "POST" });
      toast(data.message || "已保存快照");
      await loadSnapshots();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function restoreSnapshot(id, dateLabel) {
    const ok = await askConfirm(
      "回溯库存",
      `将把当前库存恢复到 ${dateLabel} 的快照状态：快照内器件按当时数量恢复，快照之后新增的器件会被归档。操作会写入出入库记录，确认继续？`,
      "确认回溯",
      true
    );
    if (!ok) return;
    try {
      const data = await apiFetch(`snapshots/${id}/restore`, { method: "POST" });
      toast(
        `${data.message}：更新 ${data.updated}，新增 ${data.created}，归档 ${data.archived}`
      );
      await Promise.all([loadParts(), loadStats(), loadBins(), loadTransactions()]);
      await loadSnapshots();
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 渲染：仪表盘 ----------------
  function renderDashboard(data) {
    const categories = data.categories || [];
    const max = Math.max(1, ...categories.map((item) => item.stock));
    $("#catBars").innerHTML = categories.length
      ? categories
          .map(
            (item) => `<div class="bar-row">
              <div class="b-name" title="${escapeHtml(item.name)}">${escapeHtml(item.name)}</div>
              <div class="bar-track"><div class="bar-fill" style="width:${((item.stock / max) * 100).toFixed(1)}%"></div></div>
              <div class="b-num">${item.stock}</div>
            </div>`
          )
          .join("")
      : `<div class="empty">暂无分类数据</div>`;

    const alerts = data.alerts || [];
    $("#alertList").innerHTML = alerts.length
      ? alerts
          .map(
            (part) => `<div class="log-row">
              <span class="log-tag ${part.status === "bad" ? "lg-out" : "lg-in"}">${STATUS_TEXT[part.status]}</span>
              <div class="log-msg"><b>${escapeHtml(part.comment)}</b> · 在库 ${part.stock}</div>
              <div style="margin-left:auto"><button class="btn btn-sm" data-dash-adjust="${part.id}">+1 入库</button></div>
            </div>`
          )
          .join("")
      : `<div class="empty">✅ 库存健康，暂无预警</div>`;

    const bins = data.bins || [];
    $("#boxMiniRow").innerHTML = bins.length
      ? bins
          .map((bin) => {
            const cls = bin.health === "good" ? "full" : bin.health === "warn" ? "hot" : bin.health === "bad" ? "bad" : "blank";
            return `<div class="mini-box ${cls}" data-mini-bin="${escapeHtml(bin.code)}" title="${escapeHtml(bin.name)}：${bin.count} 种元件">${escapeHtml(bin.code)}</div>`;
          })
          .join("")
      : `<div class="empty">尚未设置料盒库位</div>`;
  }

  // ---------------- 渲染：元器件库 ----------------
  function filteredParts() {
    const q = ($("#filterSearch").value || "").trim().toLowerCase();
    const category = $("#filterCat").value;
    const status = $("#filterStatus").value;
    const sort = $("#sortSelect").value;
    let rows = state.parts.filter((part) => {
      if (category && (part.category || "未分类") !== category) return false;
      if (status && part.status !== status) return false;
      if (q) {
        const hay = [part.comment, part.name, part.footprint, part.location, part.designator, part.supplier, part.note]
          .join(" ")
          .toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
    if (sort === "footprint") {
      rows.sort((a, b) => String(a.footprint || "").localeCompare(String(b.footprint || ""), "zh"));
    } else if (sort === "stock_asc") {
      rows.sort((a, b) => a.stock - b.stock);
    } else if (sort === "stock_desc") {
      rows.sort((a, b) => b.stock - a.stock);
    } else {
      rows.sort((a, b) => String(a.comment || "").localeCompare(String(b.comment || ""), "zh"));
    }
    return rows;
  }

  function renderInventory() {
    const rows = filteredParts();
    const body = $("#invBody");
    if (!rows.length) {
      body.innerHTML = `<tr><td colspan="8"><div class="empty">没有匹配的元器件</div></td></tr>`;
    } else {
      body.innerHTML = rows
        .map((part) => {
          const isAdmin = Session.isAdmin();
          const actions = [];
          if (!part.archived) {
            actions.push(`<button class="btn btn-sm" data-act="adjust" data-id="${part.id}">出入库</button>`);
          }
          if (isAdmin) {
            actions.push(`<button class="btn btn-sm" data-act="edit" data-id="${part.id}">编辑</button>`);
            actions.push(
              part.archived
                ? `<button class="btn btn-sm" data-act="restore" data-id="${part.id}">恢复</button>`
                : `<button class="btn btn-sm btn-danger" data-act="archive" data-id="${part.id}">归档</button>`
            );
          }
          const qty = `<span class="stock-num mono">${part.stock}</span>`;
          return `<tr class="${part.archived ? "archived-row" : ""}">
            <td class="mono part-no">${escapeHtml(part.comment)}</td>
            <td><span class="tag">${escapeHtml(part.category || "未分类")}</span></td>
            <td>${footprintTag(part.footprint)}</td>
            <td class="stock-cell">${qty}</td>
            <td class="mono">${Number(part.price || 0).toFixed(2)}</td>
            <td class="mono">${escapeHtml(part.location || "—")}</td>
            <td>${statusBadge(part.status)}</td>
            <td><div class="act">${actions.join("")}</div></td>
          </tr>`;
        })
        .join("");
    }
    $("#rowCount").textContent = `共 ${rows.length} 条`;
    const value = rows.reduce((sum, part) => sum + Number(part.value || 0), 0);
    $("#invValue").textContent = money(value);
  }

  function renderAlerts() {
    const rows = state.parts.filter((part) => !part.archived && part.status !== "good");
    const body = $("#alertBody");
    if (!rows.length) {
      body.innerHTML = `<tr><td colspan="5"><div class="empty">✅ 全部库存充足</div></td></tr>`;
      return;
    }
    body.innerHTML = rows
      .map(
        (part) => `<tr>
          <td class="mono part-no">${escapeHtml(part.comment)}</td>
          <td class="mono">${part.stock}</td>
          <td>${statusBadge(part.status)}</td>
          <td class="mono">${escapeHtml(part.location || "—")}</td>
          <td><button class="btn btn-sm" data-act="adjust" data-id="${part.id}">入库 / 出库</button></td>
        </tr>`
      )
      .join("");
  }

  // ---------------- 渲染：BOM 管理 ----------------
  function designatorPreview(value, limit = 3) {
    const items = String(value || "")
      .split(/[,;，；\s]+/)
      .map((s) => s.trim())
      .filter(Boolean);
    if (!items.length) return "—";
    const head = items.slice(0, limit).join(", ");
    return items.length > limit ? `${head} +${items.length - limit}` : head;
  }

  function bomStatusBadge(item) {
    const key = item.status || "unknown";
    return `<span class="badge ${key}">${escapeHtml(item.status_label || key)}</span>`;
  }

  function bomModelCell(item) {
    const label = escapeHtml(item.comment || "-");
    const badge = item.paired ? `<span class="pair-badge">已配对</span>` : "";
    const sub = item.paired
      ? `<span class="pair-sub">→ ${escapeHtml(item.paired_comment || "")}${item.paired_footprint ? ` · ${escapeHtml(item.paired_footprint)}` : ""}</span>`
      : `<span class="pair-sub">点击型号可配对库存</span>`;
    return `<td class="model-cell">
      <button type="button" class="model-link" data-pair-key="${escapeHtml(item.key || "")}">${label}</button>
      ${badge}${sub}
    </td>`;
  }

  function bindPairButtons() {
    $("#bomBody")
      .querySelectorAll("[data-pair-key]")
      .forEach((btn) => btn.addEventListener("click", () => openPairModal(btn.dataset.pairKey)));
  }

  function currentBoards() {
    const boards = Math.max(1, parseInt($("#bomBoards").value || "1", 10));
    $("#bomBoards").value = String(boards);
    return boards;
  }

  function batchParams() {
    return {
      bomId: $("#bomBatchSelect")?.value || "",
      purchaseId: $("#purchaseBatchSelect")?.value || "",
    };
  }

  function updateBomActions() {
    const { bomId, purchaseId } = batchParams();
    const hasBom = Boolean(bomId);
    const hasPurchase = Boolean(purchaseId);
    $("#bomFileActions").hidden = !hasBom;
    $("#bothFileActions").hidden = !(hasBom && hasPurchase);
    $("#purchaseFileActions").hidden = !hasPurchase;
    $("#btnPurchasePreview").hidden = !hasPurchase;
    $("#btnApplyPurchase").hidden = true;
    if (!hasBom && !hasPurchase) {
      $("#bomMeta").textContent = "请先选择 PCB BOM 或采购表文件，再使用对应功能";
    }
  }

  function clearOtherBatch(kind) {
    if (kind === "bom") {
      $("#purchaseBatchSelect").value = "";
      renderBatchList("purchase");
    } else {
      $("#bomBatchSelect").value = "";
      renderBatchList("bom");
    }
  }

  function resetBomResult() {
    state.bomMode = "";
    state.bomCompare = null;
    state.purchasePreview = null;
    $("#bomSummary").innerHTML = "";
    $("#bomMeta").textContent = "请选择文件后执行对应操作";
    $("#bomHead").innerHTML = `
      <tr>
        <th>状态</th><th>型号</th><th>封装</th><th>位号</th>
        <th>单板用量</th><th>需求合计</th><th>库存剩余</th><th>建议采购</th>
      </tr>`;
    $("#bomBody").innerHTML = `<tr><td colspan="8"><div class="empty">尚未对比</div></td></tr>`;
  }

  async function loadBatches() {
    try {
      const data = await apiFetch("bom/batches");
      const items = data.items || [];
      state.batches = {
        bom: items.filter((item) => item.kind === "bom"),
        purchase: items.filter((item) => item.kind === "purchase"),
      };
      renderBatchList("bom");
      renderBatchList("purchase");
      if ($("#bomBatchSelect").value && $("#purchaseBatchSelect").value) {
        clearOtherBatch("bom");
      }
      updateBomActions();
    } catch (err) {
      toast(err.message, true);
    }
  }

  function renderBatchList(kind) {
    const list = $(kind === "bom" ? "#bomBatchList" : "#purchaseBatchList");
    const select = $(kind === "bom" ? "#bomBatchSelect" : "#purchaseBatchSelect");
    if (!list || !select) return;
    const items = (state.batches && state.batches[kind]) || [];
    const current = select.value;
    select.innerHTML =
      `<option value="">请选择文件</option>` +
      items
        .map((item) => `<option value="${item.id}">${escapeHtml(item.filename || "未命名")} · ${escapeHtml(item.createdAt)}</option>`)
        .join("");
    if (items.some((item) => String(item.id) === current)) select.value = current;
    const selectedValue = select.value;

    if (!items.length) {
      list.innerHTML = `<p class="muted" style="margin:0">暂无${kind === "bom" ? " BOM" : "采购表"}记录</p>`;
      return;
    }
    list.innerHTML = items
      .map((item) => {
        const selected = String(item.id) === selectedValue;
        return `<div class="batch-row${selected ? " selected" : ""}" data-batch-row="${item.id}">
          <div class="b-main"><b>${escapeHtml(item.filename || "未命名")}</b>
            <span>${escapeHtml(item.createdAt)} · ${item.count} 项${item.projectName ? ` · ${escapeHtml(item.projectName)}` : ""}</span></div>
          ${selected ? `<span class="pair-badge">当前选用</span>` : ""}
          <button class="btn btn-sm" data-use-batch="${item.id}" data-kind="${kind}">${selected ? "已选用" : "选用"}</button>
          <button class="btn btn-sm btn-danger" data-del-batch="${item.id}" data-kind="${kind}">删除</button>
        </div>`;
      })
      .join("");
  }

  async function deleteBatch(kind, id) {
    const ok = await askConfirm("删除批次", "删除后该文件记录不可恢复（不影响已入库库存），确认删除？", "删除", true);
    if (!ok) return;
    try {
      await apiFetch(`bom/batches/${id}`, { method: "DELETE" });
      toast("已删除该批次");
      await loadBatches();
    } catch (err) {
      toast(err.message, true);
    }
  }

  let pendingMaterial = null;

  function uploadMaterial() {
    const file = $("#materialFile")?.files?.[0];
    if (!file) return toast("请选择 .xlsx / .xlsm 文件", true);
    const project = $("#materialProject").value.trim();
    if (!project) {
      $("#materialProject").focus();
      return toast("请填写项目名称", true);
    }
    pendingMaterial = file;
    $("#bomTypeFile").textContent = `已选择：${file.name}，请选择文件类型后再处理。`;
    openMask("bomTypeMask");
  }

  async function submitMaterial(kind) {
    if (!pendingMaterial) return;
    const file = pendingMaterial;
    closeMask("bomTypeMask");
    const fd = new FormData();
    fd.append("file", file);
    fd.append("project_name", $("#materialProject").value.trim());
    fd.append("force", $("#materialForce").checked ? "1" : "0");
    if (kind === "bom") {
      fd.append("exclude_test_points", $("#materialExcludeTp").checked ? "1" : "0");
    }
    try {
      const data = await apiFetch(kind === "bom" ? "bom/upload" : "purchase/upload", {
        method: "POST",
        body: fd,
      });
      const tp = data.test_points_excluded ? `，剔除测试点 ${data.test_points_excluded} 行` : "";
      $("#materialHint").textContent =
        kind === "bom"
          ? `已导入 PCB BOM ${data.count} 项${tp}`
          : `已导入采购表 ${data.count} 项（尚未入库，请先配对确认）`;
      toast(kind === "bom" ? `BOM 导入成功：${data.count} 项` : `采购表导入成功：${data.count} 项`);
      $("#materialFile").value = "";
      $("#materialForce").checked = false;
      pendingMaterial = null;
      await loadBatches();
      const select = $(kind === "bom" ? "#bomBatchSelect" : "#purchaseBatchSelect");
      if (select && data.batch?.id) {
        select.value = String(data.batch.id);
        clearOtherBatch(kind);
      }
      updateBomActions();
      if (kind === "bom") await compareBomStock();
      else await previewPurchase();
    } catch (err) {
      if (err.payload?.duplicate) {
        pendingMaterial = file;
        toast(err.message, true);
      } else {
        toast(err.message, true);
      }
    }
  }

  function renderBomStock(data) {
    const s = data.summary || {};
    state.bomCompare = data;
    state.bomMode = "stock";
    $("#btnApplyPurchase").hidden = true;
    $("#bomSummary").innerHTML = `
      <span class="chip"><b>${s.total || 0}</b> 总计</span>
      <span class="chip need_buy"><b>${s.need_buy || 0}</b> 需采购</span>
      <span class="chip enough"><b>${s.enough || 0}</b> 库存够用</span>
      <span class="chip"><b>${s.need_buy_qty || 0}</b> 建议采购总量</span>
    `;
    $("#bomMeta").textContent =
      `BOM↔库存 · ${data.source || "BOM"} · ×${data.boards} 板` +
      (s.test_points ? ` · 已忽略测试点 ${s.test_points} 行` : "");
    $("#bomHead").innerHTML = `
      <tr>
        <th>状态</th><th>型号</th><th>封装</th><th>位号</th>
        <th>单板用量</th><th>需求合计</th><th>库存剩余</th><th>建议采购</th>
      </tr>`;
    const body = $("#bomBody");
    if (!data.items.length) {
      body.innerHTML = `<tr><td colspan="8"><div class="empty">无数据</div></td></tr>`;
      return;
    }
    body.innerHTML = data.items
      .map(
        (item) => `<tr>
          <td>${bomStatusBadge(item)}</td>
          ${bomModelCell(item)}
          <td>${footprintTag(item.footprint)}</td>
          <td class="muted" title="${escapeHtml(item.designator || "")}">${escapeHtml(designatorPreview(item.designator))}</td>
          <td class="mono">${item.need_per_board}</td>
          <td class="mono">${item.need_total}</td>
          <td class="mono">${item.stock}</td>
          <td class="mono" style="color:${item.buy_need > 0 ? "var(--bad)" : "var(--good)"}">${item.buy_need}</td>
        </tr>`
      )
      .join("");
    bindPairButtons();
  }

  function renderBomPurchase(data) {
    const s = data.summary || {};
    state.bomCompare = data;
    state.bomMode = "purchase";
    $("#btnApplyPurchase").hidden = true;
    $("#bomSummary").innerHTML = `
      <span class="chip"><b>${s.total || 0}</b> 总计</span>
      <span class="chip ok"><b>${s.ok || 0}</b> 充足</span>
      <span class="chip missing"><b>${s.missing_purchase || 0}</b> 采购缺失</span>
      <span class="chip short"><b>${s.short || 0}</b> 采购不足</span>
      <span class="chip stock_short"><b>${s.stock_short || 0}</b> 库存不足</span>
      <span class="chip extra"><b>${s.extra_purchase || 0}</b> 额外采购</span>
    `;
    const bomName = data.latest_bom?.filename || "BOM";
    const buyName = data.latest_purchase?.filename || "采购表";
    $("#bomMeta").textContent = `BOM↔采购 · ${bomName} ↔ ${buyName} · ×${data.boards} 板`;
    $("#bomHead").innerHTML = `
      <tr>
        <th>状态</th><th>型号</th><th>封装</th><th>位号</th>
        <th>需求合计</th><th>采购数量</th><th>库存剩余</th><th>采购差额</th><th>库存差额</th>
      </tr>`;
    const body = $("#bomBody");
    if (!data.items.length) {
      body.innerHTML = `<tr><td colspan="9"><div class="empty">无数据</div></td></tr>`;
      return;
    }
    body.innerHTML = data.items
      .map(
        (item) => `<tr>
          <td>${bomStatusBadge(item)}</td>
          ${bomModelCell(item)}
          <td>${footprintTag(item.footprint)}</td>
          <td class="muted" title="${escapeHtml(item.designator || "")}">${escapeHtml(designatorPreview(item.designator))}</td>
          <td class="mono">${item.need_total}</td>
          <td class="mono">${item.purchased}</td>
          <td class="mono">${item.stock}</td>
          <td class="mono" style="color:${item.gap_vs_purchase < 0 ? "var(--bad)" : "var(--good)"}">${item.gap_vs_purchase > 0 ? "+" : ""}${item.gap_vs_purchase}</td>
          <td class="mono" style="color:${item.gap_vs_stock < 0 ? "var(--bad)" : "var(--good)"}">${item.gap_vs_stock > 0 ? "+" : ""}${item.gap_vs_stock}</td>
        </tr>`
      )
      .join("");
    bindPairButtons();
  }

  function renderPurchasePreview(data) {
    state.purchasePreview = data;
    state.bomMode = "purchase_preview";
    const s = data.summary || {};
    $("#btnApplyPurchase").hidden = false;
    $("#bomSummary").innerHTML = `
      <span class="chip"><b>${s.total || 0}</b> 条目</span>
      <span class="chip enough"><b>${s.matched || 0}</b> 已匹配</span>
      <span class="chip need_buy"><b>${s.unmatched || 0}</b> 待配对</span>
      <span class="chip"><b>${s.qty || 0}</b> 采购总量</span>
      <label class="check-inline" style="margin-left:8px">
        <input type="checkbox" id="purchaseCreateMissing"> 未配对型号自动新建库存
      </label>
    `;
    $("#bomMeta").textContent = `采购表配对预览 · ${data.batch?.filename || "采购表"}${data.applied ? " · 已入库" : ""}`;
    $("#bomHead").innerHTML = `
      <tr>
        <th>状态</th><th>型号</th><th>封装</th><th>采购数量</th><th>单价</th><th>目标库存</th><th>当前库存</th>
      </tr>`;
    const body = $("#bomBody");
    if (!data.items.length) {
      body.innerHTML = `<tr><td colspan="7"><div class="empty">该采购表没有可入库的条目</div></td></tr>`;
      return;
    }
    body.innerHTML = data.items
      .map((item) => {
        const badge = item.matched
          ? `<span class="badge ok">${item.paired ? "已配对" : "已匹配"}</span>`
          : `<span class="badge short">未匹配</span>`;
        const sub = item.stock_key
          ? `<span class="pair-sub">→ ${escapeHtml(item.stock_comment || "")}${item.stock_footprint ? ` · ${escapeHtml(item.stock_footprint)}` : ""}</span>`
          : `<span class="pair-sub">点击型号配对库存器件</span>`;
        return `<tr>
          <td>${badge}</td>
          <td class="model-cell">
            <button type="button" class="model-link" data-pair-key="${escapeHtml(item.key || "")}">${escapeHtml(item.comment || "-")}</button>
            ${sub}
          </td>
          <td>${footprintTag(item.footprint)}</td>
          <td class="mono">${item.qty}</td>
          <td class="mono">${item.unit_price == null ? "—" : money(item.unit_price)}</td>
          <td class="mono">${item.matched ? `${escapeHtml(item.stock_comment || "-")}` : "—"}</td>
          <td class="mono">${item.matched ? item.stock_stock : "—"}</td>
        </tr>`;
      })
      .join("");
    bindPairButtons();
  }

  async function compareBomStock() {
    const boards = currentBoards();
    const { bomId } = batchParams();
    const fd = new FormData();
    fd.append("boards", String(boards));
    if (bomId) fd.append("bom_batch_id", bomId);
    try {
      const data = await apiFetch("compare/bom-stock", { method: "POST", body: fd });
      renderBomStock(data);
      toast(`库存对比完成：需采购 ${data.summary.need_buy || 0} 项`);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function compareBomPurchase() {
    const boards = currentBoards();
    const { bomId, purchaseId } = batchParams();
    const params = new URLSearchParams({ boards: String(boards) });
    if (bomId) params.set("bom_batch_id", bomId);
    if (purchaseId) params.set("purchase_batch_id", purchaseId);
    try {
      const data = await apiFetch(`compare/bom-purchase?${params.toString()}`);
      renderBomPurchase(data);
      toast(`采购对比完成：${data.summary.total || 0} 项`);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function previewPurchase() {
    const { purchaseId } = batchParams();
    const params = new URLSearchParams();
    if (purchaseId) params.set("purchase_batch_id", purchaseId);
    try {
      const data = await apiFetch(`purchase/preview?${params.toString()}`);
      renderPurchasePreview(data);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function applyPurchase() {
    const batchId = state.purchasePreview?.batch?.id;
    if (!batchId) return toast("请先选择并预览采购表", true);
    if (state.purchasePreview.applied) return toast("该采购表已确认入库", true);
    const s = state.purchasePreview.summary || {};
    const createMissing = $("#purchaseCreateMissing")?.checked || false;
    const ok = await askConfirm(
      "采购确认入库",
      `将把采购表 ${s.qty || 0} 件物料计入库存，已匹配 ${s.matched || 0} 项${
        createMissing ? "，未配对型号将自动新建库存" : "，未配对型号会跳过"
      }。确认？`,
      "确认入库"
    );
    if (!ok) return;
    try {
      const data = await apiFetch("purchase/apply", {
        method: "POST",
        body: { purchase_batch_id: batchId, create_missing: createMissing },
      });
      toast(`入库完成：${data.count} 种，共 ${data.stock_added} 件${data.skipped?.length ? `，跳过 ${data.skipped.length} 种` : ""}`);
      await Promise.all([loadParts(), loadStats(), loadTransactions(), previewPurchase()]);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function deductStock() {
    const boards = currentBoards();
    const { bomId } = batchParams();
    const params = new URLSearchParams({ boards: String(boards) });
    if (bomId) params.set("bom_batch_id", bomId);
    try {
      const preview = await apiFetch(`bom/deduct-preview?${params.toString()}`);
      const s = preview.summary || {};
      const text = s.shortage_kinds
        ? `共 ${s.total} 种器件，将扣减 ${s.deduct_qty} 件；其中 ${s.shortage_kinds} 种库存不足（缺 ${s.shortage_qty}），将按可用库存部分扣减。确认扣库？`
        : `共 ${s.total} 种器件，将按 ${boards} 板需求扣减库存 ${s.deduct_qty} 件。确认扣库？`;
      const ok = await askConfirm("确认扣库", text, "确认扣库", s.shortage_kinds > 0);
      if (!ok) return;
      const data = await apiFetch("bom/deduct", {
        method: "POST",
        body: {
          bom_batch_id: bomId ? Number(bomId) : null,
          boards,
          allow_partial: s.shortage_kinds > 0,
        },
      });
      toast(`扣库完成：${data.count} 种，共 ${data.deducted} 件`);
      await Promise.all([loadParts(), loadStats(), loadTransactions()]);
      await compareBomStock();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function exportPurchaseCsv() {
    const boards = currentBoards();
    const { bomId } = batchParams();
    try {
      const query = new URLSearchParams({ boards: String(boards) });
      if (bomId) query.set("bom_batch_id", bomId);
      const blob = await apiBlob(`export/purchase.csv?${query.toString()}`);
      downloadBlob(blob, "需采购器件清单.csv");
      toast("已导出需采购器件清单");
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- BOM 型号配对 ----------------
  let pairState = null;
  let pairTimer = null;

  function openPairModal(bomKey) {
    const pools = [
      ...(state.bomCompare?.items || []),
      ...(state.purchasePreview?.items || []),
    ];
    const row = pools.find((item) => item.key === bomKey);
    if (!row) return;
    pairState = row;
    const need = row.need_total ?? row.qty ?? "-";
    const stock = row.stock ?? row.stock_stock ?? "-";
    $("#pairMeta").textContent =
      `BOM：${row.comment || "-"}${row.footprint ? ` · ${row.footprint}` : ""}` +
      ` · 需求合计 ${need} · 当前库存 ${stock}`;
    $("#pairSearch").value = row.comment || "";
    openMask("pairMask");
    searchPairParts(row.comment);
  }

  async function searchPairParts(keyword) {
    try {
      const data = await apiFetch(
        `parts?q=${encodeURIComponent((keyword || "").trim())}&archived=0`
      );
      renderPairList((data.items || []).slice(0, 60));
    } catch (err) {
      toast(err.message, true);
    }
  }

  function renderPairList(items) {
    const currentKey = pairState?.paired_key || "";
    const list = $("#pairList");
    if (!items.length) {
      list.innerHTML = `<p class="muted">没有匹配的库存器件，换个关键词试试。</p>`;
      return;
    }
    list.innerHTML = items
      .map(
        (part) => `<button type="button" class="pair-item" data-pair-part="${escapeHtml(part.key)}">
          <b>${escapeHtml(part.comment)} ${part.key === currentKey ? '<span class="pair-badge">当前配对</span>' : ""}</b>
          <span class="muted">${escapeHtml(part.footprint || "-")} · 库存 ${part.stock}</span>
        </button>`
      )
      .join("");
    list.querySelectorAll("[data-pair-part]").forEach((btn) => {
      btn.addEventListener("click", () => savePair(items.find((p) => p.key === btn.dataset.pairPart)));
    });
  }

  async function refreshBomView() {
    if (state.bomMode === "purchase_preview") await previewPurchase();
    else if (state.bomMode === "purchase") await compareBomPurchase();
    else await compareBomStock();
  }

  async function savePair(part) {
    if (!part || !pairState) return;
    try {
      await apiFetch("aliases", {
        method: "POST",
        body: {
          bom_key: pairState.key,
          bom_comment: pairState.comment,
          bom_footprint: pairState.footprint || "",
          stock_key: part.key,
        },
      });
      closeMask("pairMask");
      toast(`已配对：${pairState.comment} → ${part.comment}`);
      pairState = null;
      await refreshBomView();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function clearPair() {
    if (!pairState) return;
    try {
      await apiFetch(`aliases/${encodeURIComponent(pairState.key)}`, { method: "DELETE" });
      closeMask("pairMask");
      toast("已清除配对");
      pairState = null;
      await refreshBomView();
    } catch (err) {
      toast(err.message, true);
    }
  }


  function renderBoxes() {
    const grid = $("#boxGrid");
    const q = ($("#binSearch")?.value || "").trim().toLowerCase();
    const bins = state.bins.filter((bin) => {
      if (!q) return true;
      return [bin.code, bin.name, bin.note].join(" ").toLowerCase().includes(q);
    });
    if (!bins.length) {
      grid.innerHTML = `<div class="empty">${state.bins.length ? "没有匹配的料盒" : "尚未设置料盒库位，请先在设置中新增料盒，或编辑器件填写库位"}</div>`;
      return;
    }
    grid.innerHTML = bins
      .map((bin) => {
        const health = bin.health || "blank";
        const label = health === "good" ? "正常" : health === "warn" ? "需补货" : health === "bad" ? "缺货" : "空置";
        const color = health === "good" ? "good" : health === "warn" ? "warn" : health === "bad" ? "bad" : "txt-3";
        const selected = state.currentBin === bin.code ? " selected" : "";
        return `<div class="box${selected}" data-bin="${escapeHtml(bin.code)}">
          <div class="box-tag"><span>▤</span>料盒 ${escapeHtml(bin.code)}
            <span class="b-state" style="color:var(--${color})">${label}</span></div>
          <div class="box-body">
            <div class="b-meta"><span>${bin.count} 种元件</span><span>在库 <b>${bin.stock}</b></span></div>
            ${bin.count ? `<div class="muted" style="font-size:12px">${escapeHtml(bin.name)}</div>` : `<div class="box-empty-tag">— 空置，可放入物料 —</div>`}
          </div>
        </div>`;
      })
      .join("");
  }

  async function openBin(code) {
    try {
      const data = await apiFetch(`bins/${encodeURIComponent(code)}`);
      state.binDetail = data;
      state.currentBin = code;
      renderBoxes();
      renderBinModal();
      openMask("binMask");
      if (state.view === "boxes") renderBoxDetail();
    } catch (err) {
      toast(err.message, true);
    }
  }

  function renderBinModal() {
    if (!state.binDetail) return;
    const { bin, parts, summary } = state.binDetail;
    $("#binModalTitle").textContent = `${bin.name} · ${bin.code}`;
    $("#binModalBody").innerHTML = `
      <div style="display:flex;gap:18px;flex-wrap:wrap;align-items:flex-start">
        <div class="qr-box">
          <img src="${qrUrl(bin.code)}" alt="二维码 ${escapeHtml(bin.code)}">
          <div class="qr-code">${escapeHtml(bin.code)}</div>
        </div>
        <div style="flex:1;min-width:200px">
          <p class="muted">共 ${summary.count} 种元件 · 在库 ${summary.stock} · ${summary.warn ? summary.warn + " 项待处理" : "全部正常"}</p>
          <p class="muted" style="margin-top:6px">扫码内容即料盒码，可在网页或安卓端直接查询。</p>
        </div>
      </div>
      <div style="margin-top:14px">
        ${
          parts.length
            ? parts
                .map(
                  (part) => `<div class="log-row">
                    <span class="log-tag lg-in">${escapeHtml(part.comment)}</span>
                    <div class="log-msg">在库 ${part.stock} ${part.footprint ? "· " + escapeHtml(part.footprint) : ""}</div>
                    <div style="margin-left:auto;display:flex;gap:6px;align-items:center">
                      ${statusBadge(part.status)}
                      <button class="btn btn-sm" data-act="adjust" data-id="${part.id}">出入库</button>
                      <button class="btn btn-sm btn-danger" data-act="remove" data-id="${part.id}">移除</button>
                    </div>
                  </div>`
                )
                .join("")
            : `<div class="empty">该料盒暂无元件</div>`
        }
      </div>`;
  }

  function renderBoxDetail() {
    if (!state.binDetail) return;
    const { bin, parts, summary } = state.binDetail;
    const card = $("#boxDetailCard");
    card.style.display = "block";
    $("#boxDetailTitle").textContent = `料盒 ${bin.code} · ${bin.name}`;
    $("#boxDetailSub").textContent = `共 ${summary.count} 种 · 在库 ${summary.stock} · ${summary.warn ? summary.warn + " 项待处理" : "全部正常"}`;
    $("#boxDetailList").innerHTML = parts.length
      ? parts
          .map(
            (part) => `<div class="log-row">
              <span class="log-tag lg-in">${escapeHtml(part.comment)}</span>
              <div class="log-msg">在库 ${part.stock}</div>
              <div style="margin-left:auto;display:flex;gap:6px;align-items:center">
                ${statusBadge(part.status)}
                <button class="btn btn-sm" data-act="adjust" data-id="${part.id}">出入库</button>
                <button class="btn btn-sm btn-danger" data-act="remove" data-id="${part.id}">移除</button>
              </div>
            </div>`
          )
          .join("")
      : `<div class="empty">盒内暂无元件</div>`;
  }

  // ---------------- 料盒批量放入 / 移除 ----------------
  function openBinMemberModal(mode) {
    if (!state.bins.length) return toast("暂无料盒，请先新增料盒", true);
    state.binMemberMode = mode;
    const select = $("#binMemberSelect");
    select.innerHTML = state.bins
      .map(
        (bin) =>
          `<option value="${escapeHtml(bin.code)}">${escapeHtml(bin.code)} · ${escapeHtml(bin.name)}</option>`
      )
      .join("");
    if (state.currentBin && state.bins.some((bin) => bin.code === state.currentBin)) {
      select.value = state.currentBin;
    }
    $("#binMemberTitle").textContent = mode === "add" ? "批量放入料盒" : "批量移除元件";
    $("#btnBinMemberConfirm").textContent = mode === "add" ? "放入" : "移出";
    $("#binMemberHint").textContent =
      mode === "add"
        ? "勾选要放入该料盒的元器件；已在料盒中的不重复显示。"
        : "勾选要从该料盒移出的元器件。";
    $("#binMemberSearch").value = "";
    $("#binMemberCategory").value = "";
    $("#binMemberAll").checked = false;
    $("#binMemberAll").indeterminate = false;
    state.binMemberSelected = new Set();
    renderBinMemberCategories();
    renderBinMemberList();
    openMask("binMemberMask");
  }

  /** 按当前料盒与模式（放入 / 移出）取候选元器件，不含搜索与分类筛选。 */
  function binMemberBaseParts() {
    const code = $("#binMemberSelect").value;
    return state.binMemberMode === "remove"
      ? state.parts.filter((part) => (part.location || "") === code)
      : state.parts.filter((part) => (part.location || "") !== code);
  }

  /** 根据候选元器件重建分类下拉，尽量保留原选择。 */
  function renderBinMemberCategories() {
    const select = $("#binMemberCategory");
    const prev = select.value;
    const categories = [
      ...new Set(
        binMemberBaseParts()
          .map((part) => (part.category || "").trim())
          .filter(Boolean)
      ),
    ].sort((a, b) => a.localeCompare(b, "zh"));
    select.innerHTML =
      `<option value="">全部分类</option>` +
      categories
        .map((cat) => `<option value="${escapeHtml(cat)}">${escapeHtml(cat)}</option>`)
        .join("");
    select.value = categories.includes(prev) ? prev : "";
  }

  /** 同步全选框状态（全选 / 半选）与已选数量提示。 */
  function syncBinMemberAll() {
    const items = [...$("#binMemberList").querySelectorAll("input[type=checkbox]")];
    const checked = items.filter((item) => item.checked).length;
    const all = $("#binMemberAll");
    all.checked = items.length > 0 && checked === items.length;
    all.indeterminate = checked > 0 && checked < items.length;
    $("#binMemberCount").textContent = items.length
      ? `已选 ${checked} / ${items.length}`
      : "";
  }

  function renderBinMemberList() {
    const q = ($("#binMemberSearch").value || "").trim().toLowerCase();
    const category = $("#binMemberCategory").value;
    let parts = binMemberBaseParts();
    if (category) {
      parts = parts.filter((part) => (part.category || "").trim() === category);
    }
    if (q) {
      parts = parts.filter((part) =>
        [part.comment, part.footprint, part.category, part.location]
          .join(" ")
          .toLowerCase()
          .includes(q)
      );
    }
    const box = $("#binMemberList");
    if (!parts.length) {
      box.innerHTML = `<p class="muted">${
        state.binMemberMode === "remove" ? "该料盒暂无可移出的元件" : "没有可放入的元器件"
      }</p>`;
      syncBinMemberAll();
      return;
    }
    box.innerHTML = parts
      .map(
        (part) => `<label class="pair-item" style="display:flex;align-items:center;gap:8px">
          <input type="checkbox" value="${part.id}" ${
            state.binMemberSelected.has(part.id) ? "checked" : ""
          }>
          <span style="flex:1;min-width:0">
            <b>${escapeHtml(part.comment)}</b>
            <span class="muted">${escapeHtml(part.footprint || "-")}${
              part.category ? ` · ${escapeHtml(part.category)}` : ""
            } · 库存 ${part.stock}${
              part.location ? ` · 当前 ${escapeHtml(part.location)}` : ""
            }</span>
          </span>
        </label>`
      )
      .join("");
    syncBinMemberAll();
  }

  async function submitBinMembers() {
    const code = $("#binMemberSelect").value;
    if (!code) return toast("请选择料盒", true);
    const validIds = new Set(binMemberBaseParts().map((part) => part.id));
    const ids = [...(state.binMemberSelected || [])].filter((id) => validIds.has(id));
    if (!ids.length) return toast("请勾选元器件", true);
    try {
      if (state.binMemberMode === "add") {
        await apiFetch("bins/assign", { method: "POST", body: { code, partIds: ids } });
        toast(`已放入 ${ids.length} 种元器件到 ${code}`);
      } else {
        await apiFetch("bins/remove", { method: "POST", body: { code, partIds: ids } });
        toast(`已从 ${code} 移出 ${ids.length} 种元器件`);
      }
      closeMask("binMemberMask");
      await Promise.all([loadParts(), loadBins(), loadStats()]);
      if (state.binDetail && state.binDetail.bin.code === code) await openBin(code);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function removePartFromBin(part, code) {
    const binCode = code || state.binDetail?.bin.code || state.currentBin;
    if (!part || !binCode) return;
    const ok = await askConfirm(
      "移出料盒",
      `将「${part.comment}」从料盒 ${binCode} 移出？元器件仍保留在库存中。`,
      "移出",
      true
    );
    if (!ok) return;
    try {
      await apiFetch("bins/remove", {
        method: "POST",
        body: { code: binCode, partIds: [part.id] },
      });
      toast("已移出料盒");
      await Promise.all([loadParts(), loadBins(), loadStats()]);
      if (state.binDetail && state.binDetail.bin.code === binCode) await openBin(binCode);
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 供应商管理 ----------------
  async function loadSuppliers() {
    const archived = $("#supplierShowArchived")?.checked ? "1" : "0";
    try {
      const data = await apiFetch(`suppliers?archived=${archived}`);
      state.suppliers = data.items || [];
      state.supplierTypes = data.types || [];
      renderSupplierTypeOptions();
      renderSuppliers();
      const nav = $("#navSupplier");
      if (nav) nav.textContent = state.suppliers.filter((item) => !item.archived).length;
    } catch (err) {
      toast(err.message, true);
    }
  }

  function renderSupplierTypeOptions() {
    const select = $("#supplierType");
    if (select) {
      const current = select.value;
      select.innerHTML =
        `<option value="">全部商品类型</option>` +
        state.supplierTypes
          .map((type) => `<option value="${escapeHtml(type)}">${escapeHtml(type)}</option>`)
          .join("");
      select.value = state.supplierTypes.includes(current) ? current : "";
    }
    const list = $("#supplierTypeList");
    if (list) {
      list.innerHTML = state.supplierTypes
        .map((type) => `<option value="${escapeHtml(type)}"></option>`)
        .join("");
    }
  }

  function supplierHost(link) {
    try {
      return new URL(link).host || link;
    } catch (err) {
      return link || "";
    }
  }

  function renderSuppliers() {
    const body = $("#supplierBody");
    if (!body) return;
    const keyword = ($("#supplierSearch")?.value || "").trim().toLowerCase();
    const type = $("#supplierType")?.value || "";
    let items = state.suppliers.slice();
    if (type) items = items.filter((item) => (item.types || []).includes(type));
    if (keyword) {
      items = items.filter((item) =>
        [item.name, item.productTypes, item.note, item.link]
          .join(" ")
          .toLowerCase()
          .includes(keyword)
      );
    }
    $("#supplierCount").textContent = `共 ${items.length} 家供应商`;
    $("#supplierStat").textContent = type ? `已按「${type}」筛选` : "";
    if (!items.length) {
      body.innerHTML = `<tr><td colspan="6"><div class="empty">${
        state.suppliers.length ? "没有匹配的供应商" : "暂无供应商，点击右上角新增"
      }</div></td></tr>`;
      return;
    }
    const isAdmin = Session.isAdmin();
    body.innerHTML = items
      .map((item) => {
        const types = (item.types || [])
          .map((tag) => `<span class="fp-tag" style="margin:2px 4px 2px 0">${escapeHtml(tag)}</span>`)
          .join("");
        const actions = [
          `<a class="btn btn-sm" href="${escapeHtml(item.link)}" target="_blank" rel="noopener noreferrer">打开</a>`,
          `<button class="btn btn-sm" data-supplier-act="copy" data-id="${item.id}">复制链接</button>`,
        ];
        if (isAdmin) {
          actions.push(
            `<button class="btn btn-sm" data-supplier-act="edit" data-id="${item.id}">编辑</button>`
          );
          actions.push(
            item.archived
              ? `<button class="btn btn-sm" data-supplier-act="restore" data-id="${item.id}">恢复</button>`
              : `<button class="btn btn-sm btn-danger" data-supplier-act="archive" data-id="${item.id}">归档</button>`
          );
        }
        return `<tr${item.archived ? ' style="opacity:.55"' : ""}>
          <td><b>${escapeHtml(item.name)}</b>${
            item.archived ? '<span class="status st-bad" style="margin-left:6px">已归档</span>' : ""
          }</td>
          <td>${types || '<span class="muted">—</span>'}</td>
          <td>
            <a class="link" href="${escapeHtml(item.link)}" target="_blank" rel="noopener noreferrer">${
              escapeHtml(supplierHost(item.link)) || "打开链接"
            }</a>
          </td>
          <td>${item.note ? escapeHtml(item.note) : '<span class="muted">—</span>'}</td>
          <td class="muted" style="font-size:12px">${escapeHtml(
            item.updatedBy || item.createdBy || "-"
          )}<br>${escapeHtml(item.updatedAt || item.createdAt || "")}</td>
          <td><div style="display:flex;gap:6px;flex-wrap:wrap">${actions.join("")}</div></td>
        </tr>`;
      })
      .join("");
  }

  function openSupplierForm(supplier = null) {
    state.supplierEditingId = supplier ? supplier.id : null;
    $("#supplierModalTitle").textContent = supplier ? "编辑供应商" : "新增供应商";
    $("#supplierName").value = supplier ? supplier.name || "" : "";
    $("#supplierTypes").value = supplier ? supplier.productTypes || "" : "";
    $("#supplierLink").value = supplier ? supplier.link || "" : "";
    $("#supplierNote").value = supplier ? supplier.note || "" : "";
    openMask("supplierMask");
  }

  async function saveSupplier() {
    const payload = {
      name: $("#supplierName").value.trim(),
      productTypes: $("#supplierTypes").value.trim(),
      link: $("#supplierLink").value.trim(),
      note: $("#supplierNote").value.trim(),
    };
    if (!payload.name) return toast("供应商名称不能为空", true);
    if (!payload.productTypes) return toast("主要商品类型不能为空", true);
    if (!payload.link) return toast("链接不能为空", true);
    try {
      if (state.supplierEditingId) {
        await apiFetch(`suppliers/${state.supplierEditingId}`, { method: "PUT", body: payload });
        toast("已更新供应商");
      } else {
        await apiFetch("suppliers", { method: "POST", body: payload });
        toast("已新增供应商");
      }
      closeMask("supplierMask");
      await loadSuppliers();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function archiveSupplier(supplier) {
    const ok = await askConfirm(
      "归档供应商",
      `确认归档「${supplier.name}」？归档后默认不显示，可在“显示已归档”中恢复。`,
      "归档",
      true
    );
    if (!ok) return;
    try {
      await apiFetch(`suppliers/${supplier.id}`, { method: "DELETE" });
      toast("已归档");
      await loadSuppliers();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function restoreSupplier(supplier) {
    try {
      await apiFetch(`suppliers/${supplier.id}/restore`, { method: "POST" });
      toast("已恢复");
      await loadSuppliers();
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function copySupplierLink(supplier) {
    try {
      await navigator.clipboard.writeText(supplier.link || "");
      toast("链接已复制");
    } catch (err) {
      toast("复制失败，请手动复制", true);
    }
  }

  function printBinQr() {
    const code = state.binDetail ? state.binDetail.bin.code : state.currentBin;
    if (!code) return;
    const win = window.open("", "_blank", "width=620,height=420");
    if (!win) return toast("浏览器拦截了打印窗口", true);
    win.document.write(`<!DOCTYPE html><html><head><title>料盒标签 ${escapeHtml(code)}</title>
      <style>
        @page { size: 75mm 24mm; margin: 0; }
        html,body{margin:0;padding:0;background:#fff}
        .label{
          width:75mm;height:24mm;box-sizing:border-box;display:flex;align-items:center;
          justify-content:space-between;padding:2mm 3mm;background:#fff;color:#111;
          font-family:"Microsoft YaHei",Arial,sans-serif;border:0.2mm solid #ddd;
        }
        .left{display:flex;flex-direction:column;justify-content:center;gap:1mm;min-width:0}
        .code{font-family:Consolas,"Courier New",monospace;font-size:21pt;font-weight:700;letter-spacing:.4mm;white-space:nowrap}
        .sub{font-size:6.5pt;color:#666}
        .qr{width:20mm;height:20mm;display:block;flex:0 0 20mm}
      </style></head>
      <body><div class="label">
        <div class="left"><div class="code">${escapeHtml(code)}</div><div class="sub">ELEM·库 · 元器件料盒</div></div>
        <img class="qr" src="${qrUrl(code)}" alt="二维码 ${escapeHtml(code)}">
      </div>
      <script>window.onload=function(){setTimeout(function(){window.print()},300)}<\/script>
      </body></html>`);
    win.document.close();
  }

  function printAllBinLabels() {
    const bins = [...(state.bins || [])].sort((a, b) =>
      String(a.code || "").localeCompare(String(b.code || ""), "zh")
    );
    if (!bins.length) return toast("暂无可打印的料盒", true);
    const win = window.open("", "_blank", "width=900,height=700");
    if (!win) return toast("浏览器拦截了打印窗口", true);
    const labels = bins
      .map(
        (bin) => `<div class="label">
          <div class="left">
            <div class="code">${escapeHtml(bin.code || "")}</div>
            <div class="name">${escapeHtml(bin.name || `料盒 ${bin.code || ""}`)}</div>
            <div class="sub">ELEM·库 · 元器件料盒</div>
          </div>
          <img class="qr" src="${qrUrl(bin.code)}" alt="二维码 ${escapeHtml(bin.code || "")}">
        </div>`
      )
      .join("");
    win.document.write(`<!DOCTYPE html><html><head><title>料盒标签 · 全部</title>
      <style>
        @page { size: A4 portrait; margin: 5mm; }
        html,body{margin:0;padding:0;background:#fff}
        .grid{
          display:grid;grid-template-columns:repeat(3,65mm);grid-auto-rows:33mm;gap:2mm;
          justify-content:start;align-content:start;
        }
        .label{
          width:65mm;height:33mm;box-sizing:border-box;display:flex;align-items:center;
          justify-content:space-between;gap:2mm;padding:2mm;overflow:hidden;
          border:0.2mm dashed #bbb;background:#fff;color:#111;
          font-family:"Microsoft YaHei",Arial,sans-serif;break-inside:avoid;page-break-inside:avoid;
        }
        .left{display:flex;flex-direction:column;justify-content:center;gap:1mm;min-width:0;flex:1}
        .code{font-family:Consolas,"Courier New",monospace;font-size:12pt;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
        .name{font-size:7pt;color:#333;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
        .sub{font-size:5.5pt;color:#888;white-space:nowrap}
        .qr{width:24mm;height:24mm;display:block;flex:0 0 24mm}
      </style></head>
      <body><div class="grid">${labels}</div>
      <script>window.onload=function(){setTimeout(function(){window.print()},500)}<\/script>
      </body></html>`);
    win.document.close();
  }

  // ---------------- 渲染：流水 ----------------
  function renderTransactions() {
    const container = $("#txList");
    if (!state.transactions.length) {
      container.innerHTML = `<div class="empty">暂无出入库记录</div>`;
      return;
    }
    container.innerHTML = state.transactions
      .map((tx) => {
        const inbound = tx.changeQty > 0;
        return `<div class="log-row">
          <span class="log-time">${escapeHtml(tx.createdAt)}</span>
          <span class="log-tag ${inbound ? "lg-in" : "lg-out"}">${inbound ? "入库" : "出库"}</span>
          <div class="log-msg"><b>${escapeHtml(tx.partNo)}</b> ${inbound ? "+" : ""}${tx.changeQty} · 现库存 ${tx.balance} · ${escapeHtml(tx.reason || "")}</div>
          <span class="muted" style="margin-left:auto;font-size:12px">${escapeHtml(tx.username || "")}</span>
        </div>`;
      })
      .join("");
  }

  // ---------------- 渲染：用户 / 料盒管理 ----------------
  function renderUsers() {
    const container = $("#userList");
    if (!container || !Session.isAdmin()) return;
    if (!state.users.length) {
      container.innerHTML = `<p class="muted">暂无用户</p>`;
      return;
    }
    container.innerHTML = state.users
      .map((user) => {
        const statusTag =
          user.status === "active"
            ? `<span class="tag-active">已启用</span>`
            : user.status === "pending"
              ? `<span class="tag-pending">待审批</span>`
              : `<span class="tag-disabled">已停用</span>`;
        const approveBtn =
          user.status === "pending"
            ? `<button class="btn btn-sm btn-primary" data-user-act="approve" data-id="${user.id}">通过</button>`
            : "";
        const toggleBtn =
          user.status === "active"
            ? `<button class="btn btn-sm" data-user-act="disable" data-id="${user.id}">停用</button>`
            : `<button class="btn btn-sm" data-user-act="enable" data-id="${user.id}">启用</button>`;
        return `<div class="user-row">
          <div class="u-main"><b>${escapeHtml(user.displayName || user.username)}</b>
            <span>${escapeHtml(user.username)}${user.email ? ` · ${escapeHtml(user.email)}` : ""} · ${escapeHtml(user.createdAt)}</span></div>
          ${statusTag}
          <select class="field" data-role-id="${user.id}" style="padding:5px 8px">
            <option value="user" ${user.role === "user" ? "selected" : ""}>普通用户</option>
            <option value="admin" ${user.role === "admin" ? "selected" : ""}>管理员</option>
          </select>
          ${approveBtn}
          ${toggleBtn}
          <button class="btn btn-sm" data-user-act="reset" data-id="${user.id}">重置密码</button>
        </div>`;
      })
      .join("");
  }

  function renderBinManage() {
    const container = $("#binManageList");
    if (!container || !Session.isAdmin()) return;
    const form = `<div class="form-row" style="margin-bottom:8px">
      <input class="field" id="newBinCode" placeholder="料盒码，如 A-02-01">
      <input class="field" id="newBinName" placeholder="名称（可选）">
      <button class="btn" id="btnCreateBin">新增料盒</button>
    </div>`;
    const list = state.bins.length
      ? state.bins
          .map(
            (bin) => `<div class="user-row">
              <div class="u-main"><b class="mono">${escapeHtml(bin.code)}</b>
                <span>${escapeHtml(bin.name)} · ${bin.count} 种元件 / 在库 ${bin.stock}</span></div>
              ${bin.id ? `<button class="btn btn-sm" data-bin-edit="${bin.id}">改名</button>
              <button class="btn btn-sm btn-danger" data-bin-del="${bin.id}">删除</button>` : `<span class="muted" style="font-size:12px">来自器件库位</span>`}
            </div>`
          )
          .join("")
      : `<p class="muted">暂无料盒</p>`;
    container.innerHTML = form + list;
    $("#btnCreateBin")?.addEventListener("click", async () => {
      const code = $("#newBinCode").value.trim();
      if (!code) return toast("请输入料盒码", true);
      try {
        await apiFetch("bins", { method: "POST", body: { code, name: $("#newBinName").value.trim() } });
        toast("料盒已创建");
        await loadBins();
        await loadStats();
      } catch (err) {
        toast(err.message, true);
      }
    });
  }

  // ---------------- 元器件弹窗 ----------------
  let partSuggestTimer = null;

  function hidePartSuggests() {
    ["#pCommentSuggest", "#pLocationSuggest"].forEach((selector) => {
      const list = $(selector);
      if (list) {
        list.hidden = true;
        list._items = [];
      }
    });
  }

  function bindPartSuggest(inputId, listId, field) {
    const input = $(`#${inputId}`);
    const list = $(`#${listId}`);
    if (!input || !list) return;
    input.addEventListener("input", () => {
      const keyword = input.value.trim();
      clearTimeout(partSuggestTimer);
      if (!keyword) {
        list.hidden = true;
        return;
      }
      partSuggestTimer = setTimeout(() => loadPartSuggest(keyword, field, input, list), 180);
    });
    input.addEventListener("focus", () => {
      if (input.value.trim()) input.dispatchEvent(new Event("input"));
    });
    input.addEventListener("keydown", (event) => {
      if (event.key === "Escape") list.hidden = true;
    });
    input.addEventListener("blur", () => setTimeout(() => (list.hidden = true), 180));
    list.addEventListener("mousedown", (event) => {
      if (event.target.closest("button[data-part-id]")) event.preventDefault();
    });
    list.addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-part-id]");
      if (!btn) return;
      const part = (list._items || []).find((item) => item.id === Number(btn.dataset.partId));
      if (part) applyPartSuggestion(part);
    });
  }

  async function loadPartSuggest(keyword, field, input, list) {
    try {
      const data = await apiFetch(
        `parts/suggest?field=${field}&q=${encodeURIComponent(keyword)}&limit=12`
      );
      const items = data.items || [];
      list._items = items;
      list.innerHTML = items.length
        ? items
            .map(
              (part) => `<button type="button" class="suggest-item" data-part-id="${part.id}">
                <b>${escapeHtml(part.comment)} <em>${escapeHtml(part.footprint || "-")}</em></b>
                <em>${escapeHtml(part.category || "未分类")} · 库存 ${part.stock}${
                  part.location ? ` · 库位 ${escapeHtml(part.location)}` : " · 未上架"
                }</em>
              </button>`
            )
            .join("")
        : `<div class="suggest-empty">没有匹配的元器件，可直接新建</div>`;
      const rect = input.getBoundingClientRect();
      list.style.left = `${rect.left}px`;
      list.style.top = `${rect.bottom + 4}px`;
      list.style.width = `${Math.max(rect.width, 240)}px`;
      list.hidden = false;
    } catch (err) {
      list.hidden = true;
    }
  }

  /** 点击联想结果：载入已有档案并转为编辑，避免同型号重复新增。 */
  function applyPartSuggestion(part) {
    hidePartSuggests();
    state.editingId = part.id;
    $("#partModalTitle").textContent = "编辑元器件（已载入档案）";
    $("#pComment").value = part.comment || "";
    $("#pFootprint").value = part.footprint || "";
    $("#pDesignator").value = part.designator || "";
    $("#pStock").value = part.stock ?? 0;
    $("#pPrice").value = part.price ?? "";
    $("#pCategory").value = part.category || "";
    $("#pLocation").value = part.location || "";
    $("#pSupplier").value = part.supplier || "";
    $("#pNote").value = part.note || "";
    loadPartHistory(part);
    toast("已载入已有元器件，保存将更新该档案");
  }

  function openPartForm(part = null) {
    state.editingId = part ? part.id : null;
    $("#partModalTitle").textContent = part ? "编辑元器件" : "新增元器件";
    hidePartSuggests();
    $("#pComment").value = part ? part.comment || "" : "";
    $("#pFootprint").value = part ? part.footprint || "" : "";
    $("#pDesignator").value = part ? part.designator || "" : "";
    $("#pStock").value = part ? part.stock : 0;
    $("#pPrice").value = part ? part.price || "" : "";
    $("#pCategory").value = part ? part.category || "" : "";
    $("#pLocation").value = part ? part.location || "" : "";
    $("#pSupplier").value = part ? part.supplier || "" : "";
    $("#pNote").value = part ? part.note || "" : "";
    openMask("partMask");
    loadPartHistory(part);
  }

  async function loadPartHistory(part) {
    const box = $("#partHistory");
    const meta = $("#historyMeta");
    if (!box) return;
    if (!part) {
      meta.textContent = "";
      box.innerHTML = `<p class="muted">新增元器件保存后可查看出入库记录</p>`;
      return;
    }
    meta.textContent = part.comment || "";
    box.innerHTML = `<p class="muted">加载中…</p>`;
    try {
      const data = await apiFetch(
        `transactions?limit=40&partKey=${encodeURIComponent(part.key || "")}`
      );
      const items = data.items || [];
      if (!items.length) {
        box.innerHTML = `<p class="muted">暂无出入库记录</p>`;
        return;
      }
      meta.textContent = `最近 ${items.length} 条`;
      box.innerHTML = items
        .map((item) => {
          const delta = Number(item.changeQty || 0);
          const cls = delta > 0 ? "pos" : "neg";
          const sign = delta > 0 ? "+" : "";
          const reason = [item.reason || "调整", item.batchLabel || "", item.username || ""]
            .filter(Boolean)
            .join(" · ");
          return `<div class="history-row">
            <span class="h-time">${escapeHtml(item.createdAt || "")}</span>
            <span class="h-main" title="${escapeHtml(reason)}">${escapeHtml(reason)}</span>
            <span class="h-delta ${cls}">${sign}${delta}</span>
            <span class="h-bal">余 ${item.balance ?? 0}</span>
          </div>`;
        })
        .join("");
    } catch (err) {
      box.innerHTML = `<p class="muted">${escapeHtml(err.message)}</p>`;
    }
  }

  async function savePart() {
    const payload = {
      comment: $("#pComment").value.trim(),
      footprint: $("#pFootprint").value.trim(),
      designator: $("#pDesignator").value.trim(),
      stock: Number($("#pStock").value || 0),
      price: $("#pPrice").value === "" ? null : Number($("#pPrice").value),
      category: $("#pCategory").value.trim(),
      location: $("#pLocation").value.trim(),
      supplier: $("#pSupplier").value.trim(),
      note: $("#pNote").value.trim(),
    };
    if (!payload.comment) return toast("型号不能为空", true);
    try {
      if (state.editingId) {
        await apiFetch(`parts/${state.editingId}`, { method: "PUT", body: payload });
        toast("已更新元器件");
      } else {
        await apiFetch("parts", { method: "POST", body: payload });
        toast("已新增元器件");
      }
      closeMask("partMask");
      await Promise.all([loadParts(), loadStats(), loadBins()]);
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 出入库 ----------------
  function openAdjust(part, delta = 1) {
    state.adjustingPart = part;
    $("#adjustInfo").textContent = `${part.comment} ${part.footprint || ""} · 当前库存 ${part.stock}`;
    $("#adjustDelta").value = delta;
    $("#adjustReason").value = delta > 0 ? "手动入库" : "手动出库";
    openMask("adjustMask");
  }

  async function doAdjust() {
    const part = state.adjustingPart;
    if (!part) return;
    const delta = Number($("#adjustDelta").value || 0);
    if (!Number.isFinite(delta) || delta === 0) return toast("请输入非零变动数量", true);
    const confirmed = await askConfirm(
      "确认调整库存",
      `${part.comment} 变动 ${delta > 0 ? "+" : ""}${delta}，调整后库存 ${part.stock + delta}。`,
      "确认调整",
      delta < 0
    );
    if (!confirmed) return;
    try {
      const data = await apiFetch(`parts/${part.id}/adjust`, {
        method: "POST",
        body: { delta, reason: $("#adjustReason").value.trim() || "手动调整" },
      });
      toast(`调整成功，现库存 ${data.balance}`);
      closeMask("adjustMask");
      await Promise.all([loadParts(), loadStats(), loadBins(), loadTransactions()]);
      if (state.binDetail && state.binDetail.bin.code === state.currentBin) {
        await openBin(state.currentBin);
      }
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function archivePart(part) {
    const confirmed = await askConfirm(
      "归档元器件",
      `确认归档 ${part.comment}？归档后不在库存列表显示，历史流水保留。`,
      "归档",
      true
    );
    if (!confirmed) return;
    try {
      await apiFetch(`parts/${part.id}`, { method: "DELETE" });
      toast("已归档");
      await Promise.all([loadParts(), loadStats()]);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function restorePart(part) {
    try {
      await apiFetch(`parts/${part.id}/restore`, { method: "POST" });
      toast("已恢复");
      await Promise.all([loadParts(), loadStats()]);
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 导入 / 导出 ----------------
  async function doExport(kind) {
    try {
      const blob = await apiBlob(`export/parts.${kind}`);
      downloadBlob(blob, `元器件余量.${kind}`);
      toast(`已导出 元器件余量.${kind}`);
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function doImport() {
    const file = $("#importFile").files?.[0];
    if (!file) return toast("请选择 CSV 文件", true);
    const mode = $("#importMode").value;
    const confirmed = await askConfirm(
      mode === "replace" ? "覆盖初始化库存" : "合并导入库存",
      mode === "replace"
        ? "将清空当前库存台账后用 CSV 重建（历史流水保留）。确认继续？"
        : "按型号+封装更新或新增，库存以 CSV 数值为准。确认继续？",
      "开始导入",
      mode === "replace"
    );
    if (!confirmed) return;
    const fd = new FormData();
    fd.append("file", file);
    fd.append("mode", mode);
    try {
      const data = await apiFetch("import/csv", { method: "POST", body: fd });
      toast(`导入完成：新增 ${data.created} 项，更新 ${data.updated} 项`);
      closeMask("importMask");
      $("#importFile").value = "";
      await refreshAll();
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 邮箱验证码 ----------------
  function setLoginMessage(message, ok = false) {
    $("#loginMsg").textContent = message || "";
    $("#loginMsg").className = `login-msg${ok ? " ok" : ""}`;
  }

  function bindCodeButton(button, emailInput, purpose) {
    if (!button || !emailInput) return;
    let timer = null;
    const original = button.textContent;
    button.addEventListener("click", async () => {
      const email = (emailInput.value || "").trim();
      if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) {
        toast("请输入正确的邮箱地址", true);
        return;
      }
      button.disabled = true;
      button.textContent = "发送中…";
      try {
        const data = await apiFetch("auth/send-code", {
          method: "POST",
          body: { email, purpose },
        });
        toast(data.message || "验证码已发送");
        let left = Number(data.resendAfter || 60);
        button.textContent = `${left}s 后重发`;
        clearInterval(timer);
        timer = setInterval(() => {
          left -= 1;
          if (left <= 0) {
            clearInterval(timer);
            button.disabled = false;
            button.textContent = original;
          } else {
            button.textContent = `${left}s 后重发`;
          }
        }, 1000);
      } catch (err) {
        button.disabled = false;
        button.textContent = original;
        toast(err.message, true);
      }
    });
  }

  // ---------------- 主题切换 ----------------
  function applyTheme(light, persist = true) {
    document.documentElement.classList.toggle("light", light);
    const btn = $("#btnThemeToggle");
    if (btn) {
      btn.textContent = light ? "☀" : "🌙";
      btn.title = light ? "当前亮色主题，点击切换到深色" : "当前深色主题，点击切换到亮色";
    }
    if (persist) {
      try {
        localStorage.setItem("elem-theme", light ? "light" : "dark");
      } catch (e) {
        /* 忽略存储异常 */
      }
    }
  }

  function initTheme() {
    let light = false;
    try {
      light = localStorage.getItem("elem-theme") === "light";
    } catch (e) {
      light = false;
    }
    applyTheme(light, false);
  }

  // ---------------- 换绑邮箱 ----------------
  function openEmailModal() {
    $("#bindEmail").value = "";
    $("#bindCode").value = "";
    openMask("emailMask");
  }

  async function changeEmail() {
    const email = $("#bindEmail").value.trim();
    const code = $("#bindCode").value.trim();
    if (!email) return toast("请输入新邮箱", true);
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return toast("邮箱格式不正确", true);
    if (!code) return toast("请输入邮箱验证码", true);
    try {
      const data = await apiFetch("auth/change-email", { method: "POST", body: { email, code } });
      if (data.user) Session.updateUser(data.user);
      const setEmail = $("#setEmail");
      if (setEmail) setEmail.textContent = (data.user && data.user.email) || email;
      closeMask("emailMask");
      toast(data.message || "邮箱已换绑");
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- AI 授权码 ----------------
  async function loadAiCodes() {
    try {
      const data = await apiFetch("ai-codes");
      state.aiCodes = data.items || [];
      renderAiCodes();
    } catch (err) {
      const box = $("#aiCodeList");
      if (box) box.innerHTML = `<p class="muted">${escapeHtml(err.message)}</p>`;
    }
  }

  function renderAiCodes() {
    const box = $("#aiCodeList");
    if (!box) return;
    const rows = state.aiCodes.length
      ? state.aiCodes
          .map(
            (item) => `<div class="user-row" style="align-items:flex-start;flex-wrap:wrap;gap:8px">
              <div class="u-main" style="flex:1;min-width:220px">
                <b>${escapeHtml(item.label)}</b>
                <span class="mono" style="display:block;font-size:11px;color:var(--txt-2);word-break:break-all">${escapeHtml(item.code)}</span>
                <span>创建 ${escapeHtml(item.createdAt)}${
                  item.lastUsedAt ? ` · 最近使用 ${escapeHtml(item.lastUsedAt)}` : " · 尚未使用"
                }</span>
                <span class="mono" style="display:block;font-size:11px;color:var(--txt-3);word-break:break-all">测试地址：${escapeHtml(
                  `${API_ROOT}ai/capabilities?code=${encodeURIComponent(item.code)}`
                )}</span>
              </div>
              <button class="btn btn-sm" data-ai-copy="${item.id}">复制授权码</button>
              <button class="btn btn-sm" data-ai-test="${item.id}">复制测试地址</button>
              <button class="btn btn-sm btn-danger" data-ai-del="${item.id}">删除</button>
            </div>`
          )
          .join("")
      : `<p class="muted">还没有授权码，点击右上角“新增授权码”生成。</p>`;
    box.innerHTML = `${rows}
      <p class="muted" style="margin-top:12px;font-size:12px;line-height:1.7">
        接口基址：<span class="mono">${escapeHtml(API_ROOT)}</span><br>
        鉴权：请求头 <span class="mono">X-AI-Code: 授权码</span>，或查询参数 <span class="mono">?code=授权码</span><br>
        接口清单：<span class="mono">GET ${escapeHtml(API_ROOT)}ai/capabilities</span>
      </p>`;
  }

  async function createAiCode() {
    const label = $("#aiCodeLabel").value.trim();
    try {
      const data = await apiFetch("ai-codes", { method: "POST", body: { label } });
      closeMask("aiCodeMask");
      $("#aiCodeLabel").value = "";
      await loadAiCodes();
      let copied = false;
      if (data.item) {
        try {
          await navigator.clipboard.writeText(data.item.code);
          copied = true;
        } catch (e) {
          copied = false;
        }
      }
      toast(copied ? "授权码已生成并复制" : "授权码已生成");
    } catch (err) {
      toast(err.message, true);
    }
  }

  async function deleteAiCode(item) {
    const ok = await askConfirm(
      "删除授权码",
      `确认删除「${item.label}」？删除后使用该码的 AI 将立即失效。`,
      "删除",
      true
    );
    if (!ok) return;
    try {
      await apiFetch(`ai-codes/${item.id}`, { method: "DELETE" });
      toast("已删除授权码");
      await loadAiCodes();
    } catch (err) {
      toast(err.message, true);
    }
  }

  // ---------------- 事件绑定 ----------------
  function bindEvents() {
    // 登录 / 注册（邮箱验证码）
    $$(".login-tab").forEach((tab) => {
      tab.addEventListener("click", () => {
        $$(".login-tab").forEach((t) => t.classList.remove("active"));
        tab.classList.add("active");
        const isLogin = tab.dataset.auth === "login";
        $("#loginForm").hidden = !isLogin;
        $("#registerForm").hidden = isLogin;
        $("#loginMsg").textContent = "";
      });
    });

    bindCodeButton($("#btnSendRegCode"), $("#regEmail"), "register");
    bindCodeButton($("#btnSendResetCode"), $("#resetEmail"), "reset");
    bindCodeButton($("#btnSendBindCode"), $("#bindEmail"), "bind");

    // 主题 / 换绑邮箱
    $("#btnThemeToggle").addEventListener("click", () => {
      applyTheme(!document.documentElement.classList.contains("light"));
    });
    $("#btnChangeEmail").addEventListener("click", openEmailModal);
    $("#btnDoChangeEmail").addEventListener("click", changeEmail);

    // AI 授权码
    $("#btnAddAiCode").addEventListener("click", () => {
      $("#aiCodeLabel").value = "";
      openMask("aiCodeMask");
    });
    $("#btnCreateAiCode").addEventListener("click", createAiCode);
    $("#aiCodeList").addEventListener("click", (event) => {
      const copyBtn = event.target.closest("button[data-ai-copy]");
      if (copyBtn) {
        const item = state.aiCodes.find((code) => code.id === Number(copyBtn.dataset.aiCopy));
        if (!item) return;
        navigator.clipboard
          .writeText(item.code)
          .then(() => toast("授权码已复制"))
          .catch(() => toast("复制失败，请手动复制", true));
        return;
      }
      const testBtn = event.target.closest("button[data-ai-test]");
      if (testBtn) {
        const item = state.aiCodes.find((code) => code.id === Number(testBtn.dataset.aiTest));
        if (!item) return;
        const testUrl = `${API_ROOT}ai/capabilities?code=${encodeURIComponent(item.code)}`;
        navigator.clipboard
          .writeText(testUrl)
          .then(() => toast("测试地址已复制"))
          .catch(() => toast("复制失败，请手动复制", true));
        return;
      }
      const delBtn = event.target.closest("button[data-ai-del]");
      if (delBtn) {
        const item = state.aiCodes.find((code) => code.id === Number(delBtn.dataset.aiDel));
        if (item) deleteAiCode(item);
      }
    });

    $("#loginForm").addEventListener("submit", async (event) => {
      event.preventDefault();
      const account = $("#loginUser").value.trim();
      const password = $("#loginPass").value;
      try {
        const data = await apiFetch("auth/login", { method: "POST", body: { account, password } });
        Session.save(data.token, data.user);
        enterApp(data.user);
      } catch (err) {
        $("#loginMsg").textContent = err.message;
        $("#loginMsg").className = "login-msg";
      }
    });

    $("#registerForm").addEventListener("submit", async (event) => {
      event.preventDefault();
      const email = $("#regEmail").value.trim();
      const code = $("#regCode").value.trim();
      const password = $("#regPass").value;
      const confirm = $("#regPass2").value;
      const displayName = $("#regName").value.trim();
      if (!email) return setLoginMessage("请输入注册邮箱");
      if (!code) return setLoginMessage("请输入邮箱验证码");
      if (!displayName) return setLoginMessage("请输入昵称");
      if (password.length < 6) return setLoginMessage("密码至少 6 位");
      if (password !== confirm) return setLoginMessage("两次输入的密码不一致");
      try {
        const data = await apiFetch("auth/register", {
          method: "POST",
          body: { email, code, password, displayName },
        });
        setLoginMessage(data.message, true);
        $("#regCode").value = "";
        $("#regPass").value = "";
        $("#regPass2").value = "";
        if (!data.needApproval) {
          const login = await apiFetch("auth/login", { method: "POST", body: { account: email, password } });
          Session.save(login.token, login.user);
          enterApp(login.user);
        }
      } catch (err) {
        setLoginMessage(err.message);
      }
    });

    $("#linkForgot").addEventListener("click", (event) => {
      event.preventDefault();
      const typed = $("#loginUser").value.trim();
      if (/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(typed)) $("#resetEmail").value = typed;
      openMask("resetMask");
    });

    $("#btnDoReset").addEventListener("click", async () => {
      const email = $("#resetEmail").value.trim();
      const code = $("#resetCode").value.trim();
      const newPassword = $("#resetPass").value;
      if (!email || !code) return toast("请填写邮箱和验证码", true);
      if (newPassword.length < 6) return toast("新密码至少 6 位", true);
      try {
        const data = await apiFetch("auth/reset-password", {
          method: "POST",
          body: { email, code, newPassword },
        });
        closeMask("resetMask");
        $("#resetCode").value = "";
        $("#resetPass").value = "";
        $("#loginUser").value = email;
        setLoginMessage(data.message, true);
        toast("密码已重置，请使用新密码登录");
      } catch (err) {
        toast(err.message, true);
      }
    });

    $("#btnLogout").addEventListener("click", async () => {
      const ok = await askConfirm("退出登录", "确认退出当前账号？", "退出");
      if (!ok) return;
      showLogin("已退出登录", true);
    });

    // 导航
    $$(".nav-item").forEach((item) => item.addEventListener("click", () => switchView(item.dataset.view)));
    $$("[data-goto]").forEach((btn) => btn.addEventListener("click", () => switchView(btn.dataset.goto)));
    $("#menuBtn").addEventListener("click", () => {
      $("#sidebar").classList.add("open");
      $("#sidebarMask").classList.add("show");
    });
    $("#sidebarMask").addEventListener("click", () => {
      $("#sidebar").classList.remove("open");
      $("#sidebarMask").classList.remove("show");
    });

    // 搜索
    $("#globalSearch").addEventListener("input", (event) => {
      $("#filterSearch").value = event.target.value;
      if (state.view !== "inventory") switchView("inventory");
      renderInventory();
    });
    ["filterSearch", "filterCat", "filterStatus", "sortSelect"].forEach((id) => {
      $(`#${id}`).addEventListener("input", renderInventory);
      $(`#${id}`).addEventListener("change", renderInventory);
    });
    $("#showArchived").addEventListener("change", () => loadParts().catch((err) => toast(err.message, true)));

    // 料盒快速查询
    const quick = () => {
      const code = $("#binQuick").value.trim();
      if (!code) return toast("请输入或扫描料盒码", true);
      openBin(code);
    };
    $("#btnBinQuick").addEventListener("click", quick);
    $("#binQuick").addEventListener("keydown", (event) => {
      if (event.key === "Enter") {
        event.preventDefault();
        quick();
      }
    });

    // 元器件库表格事件
    $("#invBody").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-act]");
      if (!btn) return;
      const part = state.parts.find((item) => item.id === Number(btn.dataset.id));
      if (!part) return;
      if (btn.dataset.act === "adjust") openAdjust(part, Number(btn.dataset.delta || 1));
      if (btn.dataset.act === "edit") openPartForm(part);
      if (btn.dataset.act === "archive") archivePart(part);
      if (btn.dataset.act === "restore") restorePart(part);
    });

    // 预警 / 料盒详情 / 仪表盘调整
    $("#alertBody").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-act]");
      if (!btn) return;
      const part = state.parts.find((item) => item.id === Number(btn.dataset.id));
      if (part) openAdjust(part, 1);
    });
    $("#boxDetailList").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-act]");
      if (!btn) return;
      const part = state.parts.find((item) => item.id === Number(btn.dataset.id));
      if (!part) return;
      if (btn.dataset.act === "remove") {
        removePartFromBin(part, state.currentBin);
      } else {
        openAdjust(part, 1);
      }
    });
    $("#binModalBody").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-act]");
      if (!btn) return;
      const id = Number(btn.dataset.id);
      const part =
        state.parts.find((item) => item.id === id) ||
        (state.binDetail?.parts || []).find((item) => item.id === id);
      if (!part) return;
      if (btn.dataset.act === "remove") {
        removePartFromBin(part, state.binDetail?.bin.code || state.currentBin);
      } else {
        openAdjust(part, 1);
      }
    });
    $("#alertList").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-dash-adjust]");
      if (!btn) return;
      const part = state.parts.find((item) => item.id === Number(btn.dataset.dashAdjust));
      if (part) openAdjust(part, 1);
    });

    // 料盒网格
    $("#boxGrid").addEventListener("click", (event) => {
      const box = event.target.closest(".box[data-bin]");
      if (box) openBin(box.dataset.bin);
    });
    $("#boxMiniRow").addEventListener("click", (event) => {
      const box = event.target.closest("[data-mini-bin]");
      if (box) openBin(box.dataset.miniBin);
    });

    // 刷新
    $("#btnRefresh").addEventListener("click", refreshAll);
    $("#btnRefreshBins").addEventListener("click", loadBins);
    $("#btnPrintLabels").addEventListener("click", printAllBinLabels);
    $("#btnBinBatchAdd").addEventListener("click", () => openBinMemberModal("add"));
    $("#btnBinBatchRemove").addEventListener("click", () => openBinMemberModal("remove"));
    $("#btnBinMemberConfirm").addEventListener("click", submitBinMembers);
    $("#binMemberSelect").addEventListener("change", () => {
      renderBinMemberCategories();
      renderBinMemberList();
    });
    $("#binMemberSearch").addEventListener("input", renderBinMemberList);
    $("#binMemberCategory").addEventListener("change", renderBinMemberList);
    $("#binMemberAll").addEventListener("change", (event) => {
      const checked = event.target.checked;
      if (!state.binMemberSelected) state.binMemberSelected = new Set();
      $("#binMemberList")
        .querySelectorAll("input[type=checkbox]")
        .forEach((item) => {
          item.checked = checked;
          const id = Number(item.value);
          if (checked) state.binMemberSelected.add(id);
          else state.binMemberSelected.delete(id);
        });
      syncBinMemberAll();
    });
    $("#binMemberList").addEventListener("change", (event) => {
      if (!event.target.matches("input[type=checkbox]")) return;
      if (!state.binMemberSelected) state.binMemberSelected = new Set();
      const id = Number(event.target.value);
      if (event.target.checked) state.binMemberSelected.add(id);
      else state.binMemberSelected.delete(id);
      syncBinMemberAll();
    });
    $("#binSearch").addEventListener("input", renderBoxes);
    // 供应商管理
    $("#btnRefreshSuppliers").addEventListener("click", loadSuppliers);
    $("#btnAddSupplier").addEventListener("click", () => openSupplierForm());
    $("#btnSaveSupplier").addEventListener("click", saveSupplier);
    $("#supplierSearch").addEventListener("input", renderSuppliers);
    $("#supplierType").addEventListener("change", renderSuppliers);
    $("#supplierShowArchived").addEventListener("change", loadSuppliers);
    $("#supplierBody").addEventListener("click", (event) => {
      const btn = event.target.closest("button[data-supplier-act]");
      if (!btn) return;
      const supplier = state.suppliers.find((item) => item.id === Number(btn.dataset.id));
      if (!supplier) return;
      const act = btn.dataset.supplierAct;
      if (act === "edit") openSupplierForm(supplier);
      if (act === "archive") archiveSupplier(supplier);
      if (act === "restore") restoreSupplier(supplier);
      if (act === "copy") copySupplierLink(supplier);
    });
    $("#btnRefreshTx").addEventListener("click", loadTransactions);
    $("#txUserFilter").addEventListener("change", loadTransactions);

    // BOM 管理
    $("#btnUploadMaterial").addEventListener("click", uploadMaterial);
    $("#btnTypePcb").addEventListener("click", () => submitMaterial("bom"));
    $("#btnTypePurchase").addEventListener("click", () => submitMaterial("purchase"));
    $("#btnRefreshBatches").addEventListener("click", loadBatches);
    $("#btnCompareBomStock").addEventListener("click", compareBomStock);
    $("#btnCompareBomPurchase").addEventListener("click", compareBomPurchase);
    $("#btnPurchasePreview").addEventListener("click", previewPurchase);
    $("#btnApplyPurchase").addEventListener("click", applyPurchase);
    $("#btnDeductStock").addEventListener("click", deductStock);
    $("#btnExportPurchaseCsv").addEventListener("click", exportPurchaseCsv);
    ["bomBatchList", "purchaseBatchList"].forEach((id) => {
      $(`#${id}`).addEventListener("click", (event) => {
        const use = event.target.closest("[data-use-batch]");
        if (use) {
          const kind = use.dataset.kind;
          const select = $(kind === "bom" ? "#bomBatchSelect" : "#purchaseBatchSelect");
          select.value = use.dataset.useBatch;
          clearOtherBatch(kind);
          renderBatchList(kind);
          updateBomActions();
          resetBomResult();
          if (kind === "bom") {
            compareBomStock();
          } else {
            previewPurchase();
          }
          return;
        }
        const del = event.target.closest("[data-del-batch]");
        if (del) deleteBatch(del.dataset.kind, del.dataset.delBatch);
      });
    });
    $("#bomBatchSelect").addEventListener("change", () => {
      if ($("#bomBatchSelect").value) clearOtherBatch("bom");
      renderBatchList("bom");
      updateBomActions();
      resetBomResult();
    });
    $("#purchaseBatchSelect").addEventListener("change", () => {
      if ($("#purchaseBatchSelect").value) clearOtherBatch("purchase");
      renderBatchList("purchase");
      updateBomActions();
      resetBomResult();
    });
    $("#pairSearch").addEventListener("input", () => {
      clearTimeout(pairTimer);
      const q = $("#pairSearch").value.trim();
      pairTimer = setTimeout(() => searchPairParts(q), 220);
    });
    $("#btnPairClear").addEventListener("click", clearPair);
    $("#btnRefreshUsers")?.addEventListener("click", loadUsers);
    $("#btnRefreshApk")?.addEventListener("click", loadApkVersions);
    $("#btnDownloadApk")?.addEventListener("click", downloadLatestApk);
    $("#btnSnapshotNow")?.addEventListener("click", createSnapshotNow);
    $("#btnRefreshSnapshots")?.addEventListener("click", loadSnapshots);
    $("#snapshotList")?.addEventListener("click", (event) => {
      const button = event.target.closest("[data-snapshot-restore]");
      if (button) {
        restoreSnapshot(button.dataset.snapshotRestore, button.dataset.snapshotDate);
      }
    });
    $("#btnUploadApk")?.addEventListener("click", uploadApk);
    $("#apkVersionList")?.addEventListener("click", (event) => {
      const activate = event.target.closest("[data-apk-activate]");
      if (activate) activateApkVersion(activate.dataset.apkActivate);
      const remove = event.target.closest("[data-apk-delete]");
      if (remove) deleteApkVersion(remove.dataset.apkDelete);
    });

    // 导出 / 导入
    $("#btnExportCsv").addEventListener("click", () => doExport("csv"));
    $("#btnExportXlsx").addEventListener("click", () => doExport("xlsx"));
    $("#btnAddPart").addEventListener("click", () => openPartForm());
    $("#btnSavePart").addEventListener("click", savePart);
    bindPartSuggest("pComment", "pCommentSuggest", "comment");
    bindPartSuggest("pLocation", "pLocationSuggest", "location");
    window.addEventListener("resize", hidePartSuggests);
    window.addEventListener(
      "scroll",
      (event) => {
        if (event.target?.classList?.contains("suggest-list")) return;
        hidePartSuggests();
      },
      true
    );
    $("#btnImportCsv").addEventListener("click", () => openMask("importMask"));
    $("#btnDoImport").addEventListener("click", doImport);
    $("#templateLink").addEventListener("click", (event) => {
      event.preventDefault();
      window.open(apiUrl("import/template.csv"), "_blank");
    });

    // 调整 / 料盒
    $("#btnDoAdjust").addEventListener("click", doAdjust);
    $("#btnAddBin").addEventListener("click", () => {
      switchView("settings");
      setTimeout(() => $("#newBinCode")?.focus(), 200);
    });
    $("#btnBinManageAdd").addEventListener("click", () => $("#newBinCode")?.focus());
    $("#btnBoxQr").addEventListener("click", () => {
      if (!state.binDetail) return;
      renderBinModal();
      openMask("binMask");
    });
    $("#btnPrintQr").addEventListener("click", printBinQr);

    // 用户管理
    $("#userList").addEventListener("click", async (event) => {
      const btn = event.target.closest("button[data-user-act]");
      if (!btn) return;
      const id = Number(btn.dataset.id);
      const action = btn.dataset.userAct;
      try {
        if (action === "approve") await apiFetch(`users/${id}/approve`, { method: "POST" });
        if (action === "enable") await apiFetch(`users/${id}/status`, { method: "POST", body: { status: "active" } });
        if (action === "disable") {
          const ok = await askConfirm("停用账号", "停用后该账号将无法登录，确认继续？", "停用", true);
          if (!ok) return;
          await apiFetch(`users/${id}/status`, { method: "POST", body: { status: "disabled" } });
        }
        if (action === "reset") {
          const pwd = window.prompt("请输入新密码（至少 6 位）");
          if (!pwd) return;
          await apiFetch(`users/${id}/reset-password`, { method: "POST", body: { password: pwd } });
        }
        toast("操作成功");
        await loadUsers();
      } catch (err) {
        toast(err.message, true);
      }
    });
    $("#userList").addEventListener("change", async (event) => {
      const select = event.target.closest("select[data-role-id]");
      if (!select) return;
      try {
        await apiFetch(`users/${select.dataset.roleId}/role`, { method: "POST", body: { role: select.value } });
        toast("角色已更新");
        const me = await apiFetch("auth/me");
        Session.updateUser(me.user);
        document.body.classList.toggle("is-admin", me.user.role === "admin");
        $("#userRole").textContent = me.user.role === "admin" ? "管理员" : "普通用户";
        $("#setRole").textContent = me.user.role === "admin" ? "管理员" : "普通用户";
        await loadUsers();
      } catch (err) {
        toast(err.message, true);
        loadUsers();
      }
    });

    // 料盒管理
    $("#binManageList").addEventListener("click", async (event) => {
      const del = event.target.closest("button[data-bin-del]");
      const edit = event.target.closest("button[data-bin-edit]");
      if (del) {
        const ok = await askConfirm("删除料盒", "仅当料盒内没有元器件时可删除，确认继续？", "删除", true);
        if (!ok) return;
        try {
          await apiFetch(`bins/${del.dataset.binDel}`, { method: "DELETE" });
          toast("料盒已删除");
          await loadBins();
        } catch (err) {
          toast(err.message, true);
        }
      }
      if (edit) {
        const name = window.prompt("请输入新的料盒名称");
        if (name == null) return;
        try {
          await apiFetch(`bins/${edit.dataset.binEdit}`, { method: "PUT", body: { name } });
          toast("已更新");
          await loadBins();
        } catch (err) {
          toast(err.message, true);
        }
      }
    });

    // 弹窗关闭
    $$("[data-close]").forEach((el) => el.addEventListener("click", () => closeMask(el.dataset.close)));
    $$(".mask").forEach((mask) => {
      mask.addEventListener("click", (event) => {
        if (event.target !== mask) return;
        if (mask.id === "confirmMask") {
          settleConfirm(false);
          return;
        }
        mask.classList.remove("show");
      });
    });
    $("#btnConfirmYes").addEventListener("click", () => settleConfirm(true));
    $("#btnConfirmNo").addEventListener("click", () => settleConfirm(false));
    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape") {
        $$(".mask.show").forEach((mask) => mask.classList.remove("show"));
        settleConfirm(false);
      }
    });

    window.addEventListener("elem:unauthorized", () => showLogin("登录已过期，请重新登录"));
  }

  function fillCategoryOptions() {
    const categories = [...new Set(state.parts.map((part) => part.category || "未分类"))].sort((a, b) =>
      a.localeCompare(b, "zh")
    );
    const filter = $("#filterCat");
    const current = filter.value;
    filter.innerHTML = `<option value="">全部分类</option>` +
      categories.map((name) => `<option value="${escapeHtml(name)}">${escapeHtml(name)}</option>`).join("");
    filter.value = categories.includes(current) ? current : "";
    $("#categoryList").innerHTML = categories.map((name) => `<option value="${escapeHtml(name)}"></option>`).join("");
  }

  boot();
})();
