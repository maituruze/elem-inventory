package com.example.component_management_system.data

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String) : Exception(message)

data class PartItem(
    val id: Int,
    val comment: String,
    val name: String,
    val footprint: String,
    val designator: String,
    val stock: Int,
    val safety: Int,
    val location: String,
    val status: String,
    val price: Double = 0.0,
    val category: String = "",
    val supplier: String = "",
    val note: String = "",
)

data class BinItem(
    val code: String,
    val name: String,
    val count: Int,
    val stock: Int,
    val warn: Int,
    val health: String,
)

data class TransactionItem(
    val id: Int,
    val partNo: String,
    val footprint: String,
    val changeQty: Int,
    val balance: Int,
    val reason: String,
    val username: String,
    val createdAt: String,
)

data class UserItem(
    val id: Int,
    val username: String,
    val displayName: String,
    val email: String,
    val role: String,
    val status: String,
    val createdAt: String,
)

data class StatsData(
    val types: Int,
    val stock: Int,
    val warn: Int,
    val bad: Int,
    val value: Double,
    val bins: Int,
    val alerts: List<PartItem>,
    val binItems: List<BinItem>,
)

data class CompareItem(
    val key: String,
    val comment: String,
    val footprint: String,
    val designator: String,
    val needTotal: Int,
    val stock: Int,
    val buyNeed: Int,
    val status: String,
    val statusLabel: String,
)

data class BomCompareResult(
    val total: Int,
    val needBuy: Int,
    val needBuyQty: Int,
    val source: String,
    val items: List<CompareItem>,
)

data class BatchItem(
    val id: Int,
    val kind: String,
    val filename: String,
    val projectName: String,
    val count: Int,
    val createdAt: String,
)

data class PurchasePreviewItem(
    val key: String,
    val comment: String,
    val footprint: String,
    val qty: Int,
    val matched: Boolean,
    val stockKey: String,
    val stockComment: String,
    val stockStock: Int,
)

data class PurchasePreview(
    val batchId: Int,
    val applied: Boolean,
    val total: Int,
    val matched: Int,
    val unmatched: Int,
    val qty: Int,
    val items: List<PurchasePreviewItem>,
)

data class DeductPreview(
    val batchId: Int,
    val total: Int,
    val shortageKinds: Int,
    val shortageQty: Int,
    val deductQty: Int,
)

data class ApkVersionItem(
    val id: Int,
    val versionName: String,
    val versionCode: Int,
    val filename: String,
    val fileSize: Long,
    val changelog: String,
    val force: Boolean,
    val active: Boolean,
    val uploadedBy: String,
    val createdAt: String,
    val downloadPath: String,
)

data class AiCodeItem(
    val id: Int,
    val label: String,
    val code: String,
    val createdAt: String,
    val lastUsedAt: String,
)

data class SupplierItem(
    val id: Int,
    val name: String,
    val productTypes: String,
    val types: List<String>,
    val link: String,
    val note: String,
    val archived: Boolean,
    val updatedBy: String,
    val updatedAt: String,
)

data class BinDetail(
    val code: String,
    val name: String,
    val parts: List<PartItem>,
    val summary: String,
    val count: Int,
    val stock: Int,
    val warn: Int,
)

/** 云端 API：邮箱验证码注册、登录、库存/料盒/流水/用户/统计。 */
object ApiClient {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun normalizeBase(baseUrl: String): String {
        val trimmed = baseUrl.trim()
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun postJson(url: String, payload: JSONObject): JSONObject {
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun login(baseUrl: String, account: String, password: String): JSONObject {
        return postJson(
            normalizeBase(baseUrl) + "auth/login",
            JSONObject().put("account", account).put("password", password),
        )
    }

    fun sendCode(baseUrl: String, email: String, purpose: String): String {
        val json = postJson(
            normalizeBase(baseUrl) + "auth/send-code",
            JSONObject().put("email", email).put("purpose", purpose),
        )
        return json.optString("message").ifBlank { "验证码已发送" }
    }

    fun register(
        baseUrl: String,
        email: String,
        code: String,
        password: String,
        displayName: String,
    ): JSONObject {
        return postJson(
            normalizeBase(baseUrl) + "auth/register",
            JSONObject()
                .put("email", email)
                .put("code", code)
                .put("password", password)
                .put("displayName", displayName),
        )
    }

    fun resetPassword(baseUrl: String, email: String, code: String, newPassword: String): String {
        val json = postJson(
            normalizeBase(baseUrl) + "auth/reset-password",
            JSONObject()
                .put("email", email)
                .put("code", code)
                .put("newPassword", newPassword),
        )
        return json.optString("message").ifBlank { "密码已重置" }
    }

    /** 换绑邮箱，返回更新后的用户 JSON（用于刷新本地缓存）。 */
    fun changeEmail(context: Context, email: String, code: String): String {
        val body = JSONObject()
            .put("email", email)
            .put("code", code)
            .toString()
            .toRequestBody(JSON)
        val request = authenticated(context, "auth/change-email").post(body).build()
        val json = execute(request)
        return json.optJSONObject("user")?.toString().orEmpty()
    }

    fun aiCodes(context: Context): List<AiCodeItem> {
        val json = execute(authenticated(context, "ai-codes").get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            AiCodeItem(
                id = item.optInt("id"),
                label = item.optString("label"),
                code = item.optString("code"),
                createdAt = item.optString("createdAt"),
                lastUsedAt = item.optString("lastUsedAt"),
            )
        }
    }

    fun createAiCode(context: Context, label: String): AiCodeItem {
        val body = JSONObject().put("label", label).toString().toRequestBody(JSON)
        val json = execute(authenticated(context, "ai-codes").post(body).build())
        val item = json.optJSONObject("item") ?: JSONObject()
        return AiCodeItem(
            id = item.optInt("id"),
            label = item.optString("label"),
            code = item.optString("code"),
            createdAt = item.optString("createdAt"),
            lastUsedAt = item.optString("lastUsedAt"),
        )
    }

    fun deleteAiCode(context: Context, codeId: Int): JSONObject {
        val request = authenticated(context, "ai-codes/$codeId").delete().build()
        return execute(request)
    }

    fun changePassword(context: Context, oldPassword: String, newPassword: String): String {
        val body = JSONObject()
            .put("oldPassword", oldPassword)
            .put("newPassword", newPassword)
            .toString()
            .toRequestBody(JSON)
        val request = authenticated(context, "auth/password").post(body).build()
        val json = execute(request)
        return json.optString("message").ifBlank { "密码已更新" }
    }

    fun stats(context: Context): StatsData {
        val json = execute(authenticated(context, "stats").get().build())
        val stats = json.optJSONObject("stats") ?: JSONObject()
        return StatsData(
            types = stats.optInt("types"),
            stock = stats.optInt("stock"),
            warn = stats.optInt("warn"),
            bad = stats.optInt("bad"),
            value = stats.optDouble("value", 0.0),
            bins = stats.optInt("bins"),
            alerts = parsePartArray(json.optJSONArray("alerts")),
            binItems = parseBinArray(json.optJSONArray("bins")),
        )
    }

    fun parts(
        context: Context,
        query: String = "",
        status: String = "",
        includeArchived: Boolean = false,
    ): List<PartItem> {
        val path = buildString {
            append("parts?q=")
            append(URLEncoder.encode(query.trim(), "UTF-8"))
            append("&status=")
            append(URLEncoder.encode(status.trim(), "UTF-8"))
            append("&archived=")
            append(if (includeArchived) "1" else "0")
        }
        val json = execute(authenticated(context, path).get().build())
        return parsePartArray(json.optJSONArray("items"))
    }

    /** 型号 / 库位联想：field=comment 或 location，留空则全字段匹配。 */
    fun suggestParts(context: Context, field: String, query: String, limit: Int = 8): List<PartItem> {
        val path = buildString {
            append("parts/suggest?q=")
            append(URLEncoder.encode(query.trim(), "UTF-8"))
            append("&limit=")
            append(limit)
            if (field.isNotBlank()) {
                append("&field=")
                append(field)
            }
        }
        val json = execute(authenticated(context, path).get().build())
        return parsePartArray(json.optJSONArray("items"))
    }

    fun bins(context: Context): List<BinItem> {
        val json = execute(authenticated(context, "bins").get().build())
        return parseBinArray(json.optJSONArray("items"))
    }

    fun transactions(context: Context, limit: Int = 200, username: String = ""): List<TransactionItem> {
        val path = if (username.isBlank()) {
            "transactions?limit=$limit"
        } else {
            "transactions?limit=$limit&username=${URLEncoder.encode(username, "UTF-8")}"
        }
        val json = execute(authenticated(context, path).get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            TransactionItem(
                id = item.optInt("id"),
                partNo = item.optString("partNo"),
                footprint = item.optString("footprint"),
                changeQty = item.optInt("changeQty"),
                balance = item.optInt("balance"),
                reason = item.optString("reason"),
                username = item.optString("username"),
                createdAt = item.optString("createdAt"),
            )
        }
    }

    fun transactionUsers(context: Context): List<String> {
        val json = execute(authenticated(context, "transactions/users").get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { array.getString(it) }
    }

    fun users(context: Context): List<UserItem> {
        val json = execute(authenticated(context, "users").get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            UserItem(
                id = item.optInt("id"),
                username = item.optString("username"),
                displayName = item.optString("displayName"),
                email = item.optString("email"),
                role = item.optString("role"),
                status = item.optString("status"),
                createdAt = item.optString("createdAt"),
            )
        }
    }

    fun approveUser(context: Context, userId: Int): JSONObject {
        val body = JSONObject().toString().toRequestBody(JSON)
        val request = authenticated(context, "users/$userId/approve").post(body).build()
        return execute(request)
    }

    fun setUserStatus(context: Context, userId: Int, status: String): JSONObject {
        val body = JSONObject().put("status", status).toString().toRequestBody(JSON)
        val request = authenticated(context, "users/$userId/status").post(body).build()
        return execute(request)
    }

    fun compareBomStock(context: Context, boards: Int = 1, bomBatchId: Int? = null): BomCompareResult {
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("boards", boards.toString())
        if (bomBatchId != null) builder.addFormDataPart("bom_batch_id", bomBatchId.toString())
        val request = authenticated(context, "compare/bom-stock").post(builder.build()).build()
        val json = execute(request)
        val summary = json.optJSONObject("summary") ?: JSONObject()
        val array = json.optJSONArray("items") ?: JSONArray()
        val items = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            CompareItem(
                key = item.optString("key"),
                comment = item.optString("comment"),
                footprint = item.optString("footprint"),
                designator = item.optString("designator"),
                needTotal = item.optInt("need_total"),
                stock = item.optInt("stock"),
                buyNeed = item.optInt("buy_need"),
                status = item.optString("status"),
                statusLabel = item.optString("status_label"),
            )
        }
        return BomCompareResult(
            total = summary.optInt("total"),
            needBuy = summary.optInt("need_buy"),
            needBuyQty = summary.optInt("need_buy_qty"),
            source = json.optString("source"),
            items = items,
        )
    }

    fun materialBatches(context: Context, kind: String = ""): List<BatchItem> {
        val path = if (kind.isBlank()) "bom/batches" else "bom/batches?kind=$kind"
        val json = execute(authenticated(context, path).get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            BatchItem(
                id = item.optInt("id"),
                kind = item.optString("kind"),
                filename = item.optString("filename"),
                projectName = item.optString("projectName"),
                count = item.optInt("count"),
                createdAt = item.optString("createdAt"),
            )
        }
    }

    fun deleteBatch(context: Context, batchId: Int): JSONObject {
        val request = authenticated(context, "bom/batches/$batchId").delete().build()
        return execute(request)
    }

    // ---------------- APK 在线升级 ----------------

    fun appLatest(context: Context): ApkVersionItem? {
        val json = execute(authenticated(context, "app/latest").get().build())
        val item = json.optJSONObject("item") ?: return null
        return parseApkVersion(item)
    }

    fun appVersions(context: Context): List<ApkVersionItem> {
        val json = execute(authenticated(context, "app/versions").get().build())
        val array = json.optJSONArray("items") ?: JSONArray()
        return (0 until array.length()).map { parseApkVersion(array.getJSONObject(it)) }
    }

    fun uploadApk(
        context: Context,
        bytes: ByteArray,
        filename: String,
        version: String,
        changelog: String,
        force: Boolean,
        activate: Boolean,
    ): JSONObject {
        val media = "application/vnd.android.package-archive".toMediaType()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, bytes.toRequestBody(media))
            .addFormDataPart("version", version)
            .addFormDataPart("changelog", changelog)
            .addFormDataPart("force", if (force) "1" else "0")
            .addFormDataPart("activate", if (activate) "1" else "0")
            .build()
        val request = authenticated(context, "app/upload").post(body).build()
        return execute(request)
    }

    fun activateApk(context: Context, versionId: Int): JSONObject {
        val request = authenticated(context, "app/versions/$versionId/activate")
            .post("{}".toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun deleteApk(context: Context, versionId: Int): JSONObject {
        val request = authenticated(context, "app/versions/$versionId").delete().build()
        return execute(request)
    }

    fun downloadApk(
        context: Context,
        path: String,
        onProgress: (Int) -> Unit = {},
    ): ByteArray {
        val request = authenticated(context, path.trimStart('/')).get().build()
        client.newCall(request).execute().use { response ->
            val body = response.body ?: throw ApiException("下载失败：响应为空")
            if (!response.isSuccessful) {
                val raw = body.string()
                val message = try {
                    JSONObject(raw).optString("error")
                } catch (e: Exception) {
                    ""
                }.ifBlank { "下载失败 (HTTP ${response.code})" }
                throw ApiException(message)
            }
            val total = body.contentLength()
            val output = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var readTotal = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    output.write(buffer, 0, count)
                    readTotal += count
                    if (total > 0) {
                        onProgress(((readTotal * 100) / total).toInt().coerceIn(0, 100))
                    }
                }
            }
            onProgress(100)
            return output.toByteArray()
        }
    }

    private fun parseApkVersion(item: JSONObject): ApkVersionItem {
        return ApkVersionItem(
            id = item.optInt("id"),
            versionName = item.optString("versionName"),
            versionCode = item.optInt("versionCode"),
            filename = item.optString("filename"),
            fileSize = item.optLong("fileSize"),
            changelog = item.optString("changelog"),
            force = item.optBoolean("force"),
            active = item.optBoolean("active"),
            uploadedBy = item.optString("uploadedBy"),
            createdAt = item.optString("createdAt"),
            downloadPath = item.optString("downloadPath"),
        )
    }

    fun uploadMaterial(
        context: Context,
        bytes: ByteArray,
        filename: String,
        kind: String,
        projectName: String,
        force: Boolean,
        excludeTestPoints: Boolean,
    ): JSONObject {
        val media = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".toMediaType()
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, bytes.toRequestBody(media))
            .addFormDataPart("project_name", projectName)
            .addFormDataPart("force", if (force) "1" else "0")
        if (kind == "bom") {
            builder.addFormDataPart("exclude_test_points", if (excludeTestPoints) "1" else "0")
        }
        val path = if (kind == "bom") "bom/upload" else "purchase/upload"
        val request = authenticated(context, path).post(builder.build()).build()
        return execute(request)
    }

    fun purchasePreview(context: Context, purchaseBatchId: Int? = null): PurchasePreview {
        val path = if (purchaseBatchId == null) {
            "purchase/preview"
        } else {
            "purchase/preview?purchase_batch_id=$purchaseBatchId"
        }
        val json = execute(authenticated(context, path).get().build())
        val batch = json.optJSONObject("batch") ?: JSONObject()
        val summary = json.optJSONObject("summary") ?: JSONObject()
        val array = json.optJSONArray("items") ?: JSONArray()
        val items = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            PurchasePreviewItem(
                key = item.optString("key"),
                comment = item.optString("comment"),
                footprint = item.optString("footprint"),
                qty = item.optInt("qty"),
                matched = item.optBoolean("matched"),
                stockKey = item.optString("stock_key"),
                stockComment = item.optString("stock_comment"),
                stockStock = item.optInt("stock_stock"),
            )
        }
        return PurchasePreview(
            batchId = batch.optInt("id"),
            applied = json.optBoolean("applied"),
            total = summary.optInt("total"),
            matched = summary.optInt("matched"),
            unmatched = summary.optInt("unmatched"),
            qty = summary.optInt("qty"),
            items = items,
        )
    }

    fun applyPurchase(context: Context, batchId: Int, createMissing: Boolean): JSONObject {
        val body = JSONObject()
            .put("purchase_batch_id", batchId)
            .put("create_missing", createMissing)
            .toString()
            .toRequestBody(JSON)
        val request = authenticated(context, "purchase/apply").post(body).build()
        return execute(request)
    }

    fun deductPreview(context: Context, boards: Int, bomBatchId: Int? = null): DeductPreview {
        val path = buildString {
            append("bom/deduct-preview?boards=$boards")
            if (bomBatchId != null) append("&bom_batch_id=$bomBatchId")
        }
        val json = execute(authenticated(context, path).get().build())
        val summary = json.optJSONObject("summary") ?: JSONObject()
        val batch = json.optJSONObject("batch") ?: JSONObject()
        return DeductPreview(
            batchId = batch.optInt("id"),
            total = summary.optInt("total"),
            shortageKinds = summary.optInt("shortage_kinds"),
            shortageQty = summary.optInt("shortage_qty"),
            deductQty = summary.optInt("deduct_qty"),
        )
    }

    fun deductStock(
        context: Context,
        boards: Int,
        bomBatchId: Int?,
        allowPartial: Boolean,
    ): JSONObject {
        val payload = JSONObject()
            .put("boards", boards)
            .put("allow_partial", allowPartial)
        if (bomBatchId != null) payload.put("bom_batch_id", bomBatchId)
        val request = authenticated(context, "bom/deduct")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun importBins(context: Context, bytes: ByteArray, filename: String): JSONObject {
        val fileBody = bytes.toRequestBody("text/csv".toMediaType())
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, fileBody)
            .build()
        val request = authenticated(context, "bins/import").post(body).build()
        return execute(request)
    }

    fun createBin(context: Context, code: String, name: String, note: String): JSONObject {
        val payload = JSONObject()
            .put("code", code)
            .put("name", name)
            .put("note", note)
        val request = authenticated(context, "bins")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun assignBin(context: Context, code: String, partIds: List<Int>): JSONObject {
        val ids = JSONArray()
        partIds.forEach { ids.put(it) }
        val payload = JSONObject()
            .put("code", code)
            .put("partIds", ids)
        val request = authenticated(context, "bins/assign")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun removeBinParts(context: Context, code: String, partIds: List<Int>): JSONObject {
        val ids = JSONArray()
        partIds.forEach { ids.put(it) }
        val payload = JSONObject()
            .put("code", code)
            .put("partIds", ids)
        val request = authenticated(context, "bins/remove")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun binDetail(context: Context, code: String): BinDetail {
        val encoded = URLEncoder.encode(code.trim(), "UTF-8")
        val request = authenticated(context, "bins/$encoded").get().build()
        val json = execute(request)
        val bin = json.optJSONObject("bin") ?: JSONObject()
        val summary = json.optJSONObject("summary") ?: JSONObject()
        val parts = parsePartArray(json.optJSONArray("parts"))
        val count = summary.optInt("count")
        val stock = summary.optInt("stock")
        val warn = summary.optInt("warn")
        val summaryText = "共 $count 种 · 在库 $stock" +
            if (warn > 0) " · $warn 项待处理" else " · 全部正常"
        return BinDetail(
            code = bin.optString("code", code),
            name = bin.optString("name", "料盒 $code"),
            parts = parts,
            summary = summaryText,
            count = count,
            stock = stock,
            warn = warn,
        )
    }

    fun adjust(context: Context, partId: Int, delta: Int, reason: String): Int {
        val body = JSONObject()
            .put("delta", delta)
            .put("reason", reason)
            .toString()
            .toRequestBody(JSON)
        val request = authenticated(context, "parts/$partId/adjust").post(body).build()
        val json = execute(request)
        return json.optInt("balance")
    }

    fun createPart(context: Context, payload: Map<String, Any?>): JSONObject {
        val body = JSONObject().apply {
            payload.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
        }.toString().toRequestBody(JSON)
        val request = authenticated(context, "parts").post(body).build()
        return execute(request)
    }

    fun updatePart(context: Context, partId: Int, payload: Map<String, Any?>): JSONObject {
        val body = JSONObject().apply {
            payload.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
        }.toString().toRequestBody(JSON)
        val request = authenticated(context, "parts/$partId").put(body).build()
        return execute(request)
    }

    fun archivePart(context: Context, partId: Int): JSONObject {
        val request = authenticated(context, "parts/$partId").delete().build()
        return execute(request)
    }

    fun restorePart(context: Context, partId: Int): JSONObject {
        val request = authenticated(context, "parts/$partId/restore").post("{}".toRequestBody(JSON)).build()
        return execute(request)
    }

    fun suppliers(context: Context, includeArchived: Boolean = false): List<SupplierItem> {
        val path = if (includeArchived) "suppliers?archived=1" else "suppliers?archived=0"
        val json = execute(authenticated(context, path).get().build())
        return parseSupplierArray(json.optJSONArray("items"))
    }

    fun createSupplier(
        context: Context,
        name: String,
        productTypes: String,
        link: String,
        note: String,
    ): JSONObject {
        val payload = JSONObject()
            .put("name", name)
            .put("productTypes", productTypes)
            .put("link", link)
            .put("note", note)
        val request = authenticated(context, "suppliers")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun updateSupplier(
        context: Context,
        supplierId: Int,
        name: String,
        productTypes: String,
        link: String,
        note: String,
    ): JSONObject {
        val payload = JSONObject()
            .put("name", name)
            .put("productTypes", productTypes)
            .put("link", link)
            .put("note", note)
        val request = authenticated(context, "suppliers/$supplierId")
            .put(payload.toString().toRequestBody(JSON))
            .build()
        return execute(request)
    }

    fun archiveSupplier(context: Context, supplierId: Int): JSONObject {
        val request = authenticated(context, "suppliers/$supplierId").delete().build()
        return execute(request)
    }

    fun restoreSupplier(context: Context, supplierId: Int): JSONObject {
        val request = authenticated(context, "suppliers/$supplierId/restore")
            .post("{}".toRequestBody(JSON))
            .build()
        return execute(request)
    }

    private fun parseSupplierArray(array: JSONArray?): List<SupplierItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val typesArray = item.optJSONArray("types") ?: JSONArray()
            SupplierItem(
                id = item.optInt("id"),
                name = item.optString("name"),
                productTypes = item.optString("productTypes"),
                types = (0 until typesArray.length()).map { typesArray.optString(it) },
                link = item.optString("link"),
                note = item.optString("note"),
                archived = item.optBoolean("archived"),
                updatedBy = item.optString("updatedBy", item.optString("createdBy")),
                updatedAt = item.optString("updatedAt", item.optString("createdAt")),
            )
        }
    }

    fun importCsv(context: Context, bytes: ByteArray, filename: String, mode: String): JSONObject {
        val fileBody = bytes.toRequestBody("text/csv".toMediaType())
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, fileBody)
            .addFormDataPart("mode", mode)
            .build()
        val request = authenticated(context, "import/csv").post(body).build()
        return execute(request)
    }

    fun exportCsv(context: Context): ByteArray {
        val request = authenticated(context, "export/parts.csv").get().build()
        return executeRaw(request)
    }

    private fun parsePartArray(array: JSONArray?): List<PartItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            PartItem(
                id = item.optInt("id"),
                comment = item.optString("comment"),
                name = item.optString("name"),
                footprint = item.optString("footprint"),
                designator = item.optString("designatorPreview"),
                stock = item.optInt("stock"),
                safety = item.optInt("safety"),
                location = item.optString("location"),
                status = item.optString("status", "good"),
                price = item.optDouble("price", 0.0),
                category = item.optString("category"),
                supplier = item.optString("supplier"),
                note = item.optString("note"),
            )
        }
    }

    private fun parseBinArray(array: JSONArray?): List<BinItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            BinItem(
                code = item.optString("code"),
                name = item.optString("name"),
                count = item.optInt("count"),
                stock = item.optInt("stock"),
                warn = item.optInt("warn"),
                health = item.optString("health", "blank"),
            )
        }
    }

    private fun authenticated(context: Context, path: String): Request.Builder {
        val token = SessionStore.token(context)
        return Request.Builder()
            .url(SessionStore.baseUrl(context) + path)
            .header("Authorization", "Bearer $token")
    }

    private fun execute(request: Request): JSONObject {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val json = try {
                if (raw.trim().startsWith("{")) JSONObject(raw) else JSONObject()
            } catch (e: Exception) {
                JSONObject()
            }
            if (!response.isSuccessful || json.optBoolean("ok", false).not()) {
                val message = json.optString("error").ifBlank { "请求失败 (HTTP ${response.code})" }
                throw ApiException(message)
            }
            return json
        }
    }

    private fun executeRaw(request: Request): ByteArray {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                val message = (try {
                    JSONObject(String(raw, Charsets.UTF_8)).optString("error")
                } catch (e: Exception) {
                    ""
                }).ifBlank { "下载失败 (HTTP ${response.code})" }
                throw ApiException(message)
            }
            return raw
        }
    }
}
