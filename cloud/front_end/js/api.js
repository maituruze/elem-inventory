/* ELEM·库 前端 API 基础层 */
const API_ROOT = new URL("api/", document.baseURI).href;

const Session = {
  get token() {
    return localStorage.getItem("elem_token") || "";
  },
  get user() {
    try {
      return JSON.parse(localStorage.getItem("elem_user") || "null");
    } catch (e) {
      return null;
    }
  },
  save(token, user) {
    localStorage.setItem("elem_token", token);
    localStorage.setItem("elem_user", JSON.stringify(user || {}));
  },
  updateUser(user) {
    localStorage.setItem("elem_user", JSON.stringify(user || {}));
  },
  clear() {
    localStorage.removeItem("elem_token");
    localStorage.removeItem("elem_user");
  },
  isAdmin() {
    return (this.user && this.user.role) === "admin";
  },
};

function apiUrl(path) {
  return API_ROOT + String(path || "").replace(/^\/+/, "");
}

async function apiFetch(path, options = {}) {
  const opts = { ...options };
  const headers = new Headers(options.headers || {});
  if (Session.token) headers.set("Authorization", `Bearer ${Session.token}`);
  let body = options.body;
  if (body && !(body instanceof FormData) && typeof body !== "string") {
    headers.set("Content-Type", "application/json");
    body = JSON.stringify(body);
  }
  opts.headers = headers;
  opts.body = body;

  const res = await fetch(apiUrl(path), opts);
  const type = res.headers.get("content-type") || "";
  let data = null;
  if (type.includes("application/json")) {
    try {
      data = await res.json();
    } catch (e) {
      data = null;
    }
  }
  if (!res.ok || (data && data.ok === false)) {
    const message = (data && data.error) || `请求失败 (${res.status})`;
    const error = new Error(message);
    error.status = res.status;
    error.payload = data;
    if (res.status === 401 && !String(path).includes("auth/login")) {
      Session.clear();
      window.dispatchEvent(new Event("elem:unauthorized"));
    }
    throw error;
  }
  return data;
}

async function apiBlob(path) {
  const headers = new Headers();
  if (Session.token) headers.set("Authorization", `Bearer ${Session.token}`);
  const res = await fetch(apiUrl(path), { headers });
  if (!res.ok) {
    let message = `下载失败 (${res.status})`;
    try {
      const data = await res.json();
      if (data && data.error) message = data.error;
    } catch (e) {
      /* ignore */
    }
    throw new Error(message);
  }
  return res.blob();
}

function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function qrUrl(code) {
  return apiUrl(`bins/${encodeURIComponent(code)}/qr.png`);
}
