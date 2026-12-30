package com.example.stockscanner.net

import com.example.stockscanner.parser.OcrTextUtils
import com.example.stockscanner.parser.ScannedPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL

data class HubInfo(
    val service: String,
    val appVersion: String,
    val apiVersion: String,
    val baseUrl: String,
    val activeInstruments: Int,
    val brokersCount: Int,
    val newsFeedStatus: String,
    val parsers: List<String>,
)

data class ProfileSlot(
    val slotNo: Int,
    val displayName: String,
    val email: String = "",
    val isMaster: Boolean,
    val pinConfigured: Boolean,
    val eduAck: Boolean,
)

data class AuthState(
    val authenticated: Boolean,
    val activeProfile: ProfileSlot?,
    val profiles: List<ProfileSlot>,
)

data class SavedConfirmation(
    val inputSymbol: String,
    val matchedSymbol: String,
    val broker: String,
    val shares: Double,
    val avgCost: Double,
    val currency: String,
    val action: String,
    val autoTracked: Boolean?,
    val savedAtLabel: String = "",
)

data class BatchImportResult(
    val savedCount: Int,
    val savedDetails: List<String>,
    val savedItems: List<SavedConfirmation>,
    val unmatchedSymbols: List<String>,
    val errorMessages: List<String>,
    val rawMessage: String,
)

/**
 * Lightweight client for Stock Market Tracker API Hub v1.
 * Uses a single configurable [baseUrl] so switching from LAN testing to a
 * future public server (quotes, news, portfolio sync) requires zero code changes.
 */
class HubApiClient(initialBaseUrl: String = DEFAULT_BASE_URL) {

    @Volatile
    var baseUrl: String = normalizeUrl(initialBaseUrl)
        private set

    private val cookieManager = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    init {
        CookieHandler.setDefault(cookieManager)
    }

    fun updateBaseUrl(raw: String) {
        val norm = normalizeUrl(raw)
        if (norm != baseUrl) {
            baseUrl = norm
            cookieManager.cookieStore.removeAll()
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_BASE_URL
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed
        else "http://$trimmed"
    }

    private fun request(method: String, path: String, jsonBody: JSONObject? = null): Pair<Int, String> {
        val url = URL("$baseUrl$path")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 6_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (jsonBody != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(jsonBody.toString()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use(BufferedReader::readText) } ?: ""
            code to body
        } finally {
            conn.disconnect()
        }
    }

    suspend fun fetchHubInfo(): Result<HubInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = request("GET", "/api/v1/hub/info")
            if (code !in 200..299) error("HTTP $code")
            val obj = JSONObject(body)
            val stats = obj.optJSONObject("stats")
            val caps = obj.optJSONObject("capabilities")
            val parsersArr = obj.optJSONArray("scanner_parsers") ?: JSONArray()
            val parsers = (0 until parsersArr.length()).map { parsersArr.getString(it) }
            HubInfo(
                service = obj.optString("service", "stock-market-tracker"),
                appVersion = obj.optString("app_version", "?"),
                apiVersion = obj.optString("api_version", "v1"),
                baseUrl = obj.optString("base_url", baseUrl),
                activeInstruments = stats?.optInt("active_instruments", 0) ?: 0,
                brokersCount = stats?.optInt("brokers_count", 0) ?: 0,
                newsFeedStatus = caps?.optString("news_feed", "planned") ?: "planned",
                parsers = parsers,
            )
        }
    }

    suspend fun fetchAuthMe(): Result<AuthState> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = request("GET", "/api/auth/me?minimal=1")
            if (code !in 200..299) error("HTTP $code")
            val obj = JSONObject(body)
            val arr = obj.optJSONArray("profiles") ?: JSONArray()
            val profiles = (0 until arr.length()).map { parseProfile(arr.getJSONObject(it)) }
            val active = obj.optJSONObject("active_profile")?.let(::parseProfile)
            AuthState(
                authenticated = obj.optBoolean("authenticated", false),
                activeProfile = active,
                profiles = profiles,
            )
        }
    }

    suspend fun login(identifier: String, pin: String): Result<ProfileSlot> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("identifier", identifier.trim()).put("pin", pin.trim())
            val (code, body) = request("POST", "/api/auth/login", payload)
            val obj = JSONObject(body.ifBlank { "{}" })
            if (code !in 200..299) error(obj.optString("error", "Błąd logowania (HTTP $code)"))
            parseProfile(obj.getJSONObject("active_profile"))
        }
    }

    suspend fun ackEdu(): Result<ProfileSlot> = withContext(Dispatchers.IO) {
        runCatching {
            val (code, body) = request("POST", "/api/auth/ack-edu", JSONObject())
            val obj = JSONObject(body.ifBlank { "{}" })
            if (code !in 200..299) error(obj.optString("error", "HTTP $code"))
            parseProfile(obj.getJSONObject("active_profile"))
        }
    }

    suspend fun logout(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            request("POST", "/api/auth/logout", JSONObject())
            cookieManager.cookieStore.removeAll()
            Unit
        }
    }

    suspend fun fetchPortfolioPositions(): Result<List<Pair<ScannedPosition, SavedConfirmation>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (code, body) = request("GET", "/api/investor/portfolio")
                val obj = JSONObject(body.ifBlank { "{}" })
                if (code !in 200..299) error(obj.optString("error", "HTTP $code"))
                val arr = obj.optJSONArray("positions") ?: JSONArray()
                val out = mutableListOf<Pair<ScannedPosition, SavedConfirmation>>()
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    val sym = p.optString("symbol").trim().uppercase()
                    val broker = p.optString("broker", "OTHER").trim().uppercase()
                    val shares = p.optDouble("shares", 0.0)
                    val avg = p.optDouble("avg_cost", 0.0)
                    val cur = p.optString("currency", "USD").trim().uppercase()
                    val notes = p.optString("notes", "")
                    val autoTracked = if (p.has("auto_tracked") && !p.isNull("auto_tracked")) p.optBoolean("auto_tracked") else null
                    val rawTs = p.optString("updated_at", "")
                    val savedAtLabel = if (rawTs.length >= 16 && rawTs.contains('T')) rawTs.substring(11, 16) + " UTC" else ""
                    val posId = "server_${p.optInt("id", i)}"
                    val pos = ScannedPosition(
                        id = posId,
                        symbol = sym,
                        shares = shares,
                        avgCost = avg,
                        currency = cur,
                        broker = broker,
                        rawSnippet = "Z bazy (zapisana pozycja)",
                        notes = notes,
                    )
                    val conf = SavedConfirmation(
                        inputSymbol = sym,
                        matchedSymbol = sym,
                        broker = broker,
                        shares = shares,
                        avgCost = avg,
                        currency = cur,
                        action = "saved",
                        autoTracked = autoTracked,
                        savedAtLabel = savedAtLabel,
                    )
                    out += pos to conf
                }
                out
            }
        }

    suspend fun savePositionsBatch(positions: List<ScannedPosition>, defaultBroker: String): Result<BatchImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                for (p in positions) {
                    arr.put(
                        JSONObject()
                            .put("symbol", p.symbol.trim().uppercase())
                            .put("broker", p.broker.trim().uppercase())
                            .put("shares", p.shares)
                            .put("avg_cost", p.avgCost.coerceAtLeast(0.0))
                            .put("currency", p.currency)
                            .put("notes", p.notes)
                    )
                }
                val payload = JSONObject()
                    .put("default_broker", defaultBroker)
                    .put("allow_zero_shares", true)
                    .put("auto_create", true)
                    .put("positions", arr)
                val (code, body) = request("POST", "/api/investor/positions/batch", payload)
                val obj = JSONObject(body.ifBlank { "{}" })
                if (code !in 200..299) error(obj.optString("error", "Błąd zapisu (HTTP $code)"))
                val savedArr = obj.optJSONArray("saved") ?: JSONArray()
                val unmatchedArr = obj.optJSONArray("unmatched") ?: JSONArray()
                val errArr = obj.optJSONArray("errors") ?: JSONArray()
                val savedItems = (0 until savedArr.length()).map {
                    val s = savedArr.getJSONObject(it)
                    val inp = s.optString("input_symbol")
                    val matched = s.optString("matched_symbol")
                    val broker = s.optString("broker")
                    val sh = s.optDouble("shares", 0.0)
                    val avg = s.optDouble("avg_cost", 0.0)
                    val cur = s.optString("currency", "USD")
                    val action = s.optString("action", "saved")
                    val tracked = if (s.has("auto_tracked") && !s.isNull("auto_tracked")) s.optBoolean("auto_tracked") else null
                    val nowLabel = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
                    SavedConfirmation(
                        inputSymbol = inp,
                        matchedSymbol = matched,
                        broker = broker,
                        shares = sh,
                        avgCost = avg,
                        currency = cur,
                        action = action,
                        autoTracked = tracked,
                        savedAtLabel = nowLabel,
                    )
                }
                val savedDetails = savedItems.map { s ->
                    val sharesTxt = if (s.shares <= 0.0) "do uzupełnienia" else "${OcrTextUtils.formatExactDecimal(s.shares)} szt."
                    val priceTxt = if (s.avgCost > 0.0) " @ ${OcrTextUtils.formatExactDecimal(s.avgCost)} ${s.currency}" else ""
                    if (s.action == "kept") {
                        "${s.matchedSymbol} (już w bazie — zachowano ilość, ${s.broker})"
                    } else if (s.inputSymbol.equals(s.matchedSymbol, ignoreCase = true)) {
                        "${s.matchedSymbol} ($sharesTxt$priceTxt, ${s.broker}) → ${s.action}"
                    } else {
                        "${s.inputSymbol} → ${s.matchedSymbol} ($sharesTxt$priceTxt, ${s.broker}) → ${s.action}"
                    }
                }
                val unmatched = (0 until unmatchedArr.length()).map {
                    unmatchedArr.getJSONObject(it).optString("symbol")
                }
                val errs = (0 until errArr.length()).map {
                    val e = errArr.getJSONObject(it)
                    "${e.optString("symbol")}: ${e.optString("error")}"
                }
                BatchImportResult(
                    savedCount = savedArr.length(),
                    savedDetails = savedDetails,
                    savedItems = savedItems,
                    unmatchedSymbols = unmatched,
                    errorMessages = errs,
                    rawMessage = "Zapisano: ${savedArr.length()}, niedopasowanych: ${unmatched.size}, błędów: ${errs.size}.",
                )
            }
        }

    private fun parseProfile(obj: JSONObject) = ProfileSlot(
        slotNo = obj.optInt("slot_no", 1),
        displayName = obj.optString("display_name", "Profil"),
        email = obj.optString("email", ""),
        isMaster = obj.optBoolean("is_master", false),
        pinConfigured = obj.optBoolean("pin_configured", false),
        eduAck = obj.optBoolean("edu_ack", false),
    )

    companion object {
        const val DEFAULT_BASE_URL = "http://10.124.50.202:5050"
    }
}
