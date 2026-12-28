package family.kandp.app.ha

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import family.kandp.app.HouseConfig
import family.kandp.app.care.CareTask
import family.kandp.app.care.describe
import family.kandp.app.care.parseTasks
import family.kandp.app.care.starterTasks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

sealed interface Conn {
    data object Idle : Conn
    data object Connecting : Conn
    data object StartingTailscale : Conn
    data object Connected : Conn
    data class Problem(val message: String, val offerTailscale: Boolean = false) : Conn
}

/**
 * One connection to Home Assistant, signed in as the phone's owner.
 * Lights stay live over the WebSocket API; the camera uses HLS through HA.
 */
class HomeAssistant(context: Context, private val scope: CoroutineScope) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
    private val probe = http.newBuilder().callTimeout(4000, TimeUnit.MILLISECONDS).build()
    private val store = SecureStore(context)
    private val tailscale = Tailscale(context)
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val tracked = HouseConfig.allLightIds.toSet()

    private val _signedIn = MutableStateFlow(store.get(REFRESH) != null)
    val signedIn: StateFlow<Boolean> = _signedIn
    private val _conn = MutableStateFlow<Conn>(Conn.Idle)
    val conn: StateFlow<Conn> = _conn
    private val _lights = MutableStateFlow<Map<String, Light>>(emptyMap())
    val lights: StateFlow<Map<String, Light>> = _lights
    /** The home care list; starts with the copy saved on the phone. Null = never loaded. */
    private val _care = MutableStateFlow(prefs.getString(CARE, null)?.let { saved ->
        runCatching { parseTasks(Json.parseToJsonElement(saved) as JsonArray) }.getOrNull()
    })
    val care: StateFlow<List<CareTask>?> = _care
    /** True when loading the starter list was interrupted, so it can be finished. */
    private val _starterPending = MutableStateFlow(prefs.getBoolean(STARTER, false))
    val starterPending: StateFlow<Boolean> = _starterPending

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    @Volatile var baseUrl: String? = null; private set
    @Volatile private var access: String? = null
    @Volatile private var accessUntil = 0L
    @Volatile private var ws: WebSocket? = null
    @Volatile private var wanted = false
    private var retryJob: Job? = null
    private var retryDelay = 2_000L
    private var connecting = false
    private var askedTailscale = false
    private var askedTailscaleAt = 0L
    private val nextId = AtomicInteger(10)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JsonElement?>>()

    // ---- lifecycle (the activity calls these from onStart / onStop) ----

    fun start() {
        wanted = true
        Tailscale.inUse = true
        tailscale.keepConnected()
        if (System.currentTimeMillis() - askedTailscaleAt > 60_000) askedTailscale = false
        if (_signedIn.value) scope.launch { connect() }
    }

    fun stop() {
        wanted = false
        retryJob?.cancel()
        ws?.close(1000, null)
        ws = null
        baseUrl = null
        _conn.value = Conn.Idle
        Tailscale.inUse = false
        // The login page opens in the browser, so give sign-in more time before turning Tailscale off.
        tailscale.disconnectLater(if (prefs.contains("oauth_state")) 10 else 2)
    }

    fun openTailscale() = tailscale.open()

    fun clearNotice() { _notice.value = null }

    // ---- sign-in ----

    /** Returns the login page to open, or null (with conn = Problem) when HA can't be reached. */
    suspend fun beginSignIn(): Uri? {
        if (connecting) return null
        connecting = true
        _notice.value = null
        _conn.value = Conn.Connecting
        val base = try {
            pickBase()
        } finally { // also when the screen is rebuilt midway, such as unfolding the phone
            connecting = false
            if (_conn.value !is Conn.Problem) _conn.value = Conn.Idle
        }
        if (base == null) return null
        val state = UUID.randomUUID().toString()
        prefs.edit().putString("oauth_state", state).putString("oauth_base", base).apply()
        return Uri.parse(authorizeUrl(base, HouseConfig.CLIENT_ID, HouseConfig.REDIRECT_URI, state))
    }

    suspend fun finishSignIn(uri: Uri) {
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val base = prefs.getString("oauth_base", null)
        if (code == null || base == null || state != prefs.getString("oauth_state", null)) {
            _notice.value = "Sign-in didn't finish. Please try again."
            return
        }
        prefs.edit().remove("oauth_state").apply()
        try {
            val json = tokenCall(base, FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("client_id", HouseConfig.CLIENT_ID)
                .build())
            val refresh = json?.get("refresh_token")?.jsonPrimitive?.contentOrNull
            if (json == null || refresh == null) {
                _notice.value = "Home Assistant didn't accept the sign-in. Please try again."
                return
            }
            store.put(REFRESH, refresh)
            saveAccess(json)
            _signedIn.value = true
            connect()
        } catch (e: IOException) {
            _notice.value = "Lost Home Assistant during sign-in. Please try again."
        }
    }

    fun signOut() {
        stop()
        store.put(REFRESH, null)
        access = null
        _lights.value = emptyMap()
        _care.value = null
        prefs.edit().remove(CARE).apply()
        _signedIn.value = false
    }

    private fun saveAccess(json: JsonObject) {
        access = json["access_token"]?.jsonPrimitive?.contentOrNull
        val secs = json["expires_in"]?.jsonPrimitive?.intOrNull ?: 1800
        accessUntil = System.currentTimeMillis() + (secs - 60) * 1000L
    }

    /** POST /auth/token. Null means HA refused (400); IOException means it couldn't be reached. */
    private suspend fun tokenCall(base: String, form: FormBody): JsonObject? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url("$base/auth/token").post(form).build()).execute().use { r ->
            if (r.code == 400 || r.code == 401 || r.code == 403) return@use null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            Json.parseToJsonElement(r.body!!.string()).jsonObject
        }
    }

    /** A valid access token, refreshing it if needed. Null = the refresh token was revoked. */
    private suspend fun accessToken(base: String): String? {
        access?.let { if (System.currentTimeMillis() < accessUntil) return it }
        val refresh = store.get(REFRESH) ?: return null
        val json = tokenCall(base, FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refresh)
            .add("client_id", HouseConfig.CLIENT_ID)
            .build()) ?: return null
        saveAccess(json)
        return access
    }

    /** Finds a working address, turning Tailscale on if needed. On failure, conn says what's wrong. */
    private suspend fun pickBase(): String? {
        val home = HouseConfig.HA_HOME
        val ts = HouseConfig.HA_TAILSCALE
        fun fail(message: String, offer: Boolean = false): String? {
            _conn.value = Conn.Problem(message, offer)
            return null
        }
        return when (chooseRoute(tailscale.netState())) {
            Route.EITHER -> chooseBase(home, ts, reachable = ::reachable)
                ?: fail("Home Assistant isn't answering. Retrying…")
            Route.HOME -> home.takeIf { reachable(it) } ?: fail("Home Assistant isn't answering. Retrying…")
            Route.TAILSCALE -> ts.takeIf { reachable(it) || reachable(it) }
                ?: fail("Tailscale is on, but the house isn't answering. Retrying…")
            Route.OFFLINE -> fail("No internet connection.")
            Route.OTHER_VPN -> fail("Another VPN is on, so Tailscale can't start by itself.", offer = tailscale.installed)
            Route.START_TAILSCALE -> when {
                !tailscale.installed -> fail("Away from home, K&P needs the Tailscale app.")
                !startTailscale() -> fail("Tailscale is off. Open it and connect.", offer = true)
                else -> ts.takeIf { reachable(it) || reachable(it) }
                    ?: fail("Tailscale is on, but the house isn't answering. Retrying…")
            }
        }
    }

    /**
     * Asks Tailscale to connect and waits for it to come up. Asks only once per visit to the app
     * unless it worked, since a signed-out Tailscale opens itself on top of K&P.
     */
    private suspend fun startTailscale(): Boolean {
        val now = System.currentTimeMillis()
        if (askedTailscale || now - askedTailscaleAt < 60_000) return false
        askedTailscale = true
        askedTailscaleAt = now
        _conn.value = Conn.StartingTailscale
        tailscale.connect()
        repeat(30) {
            delay(500)
            if (tailscale.netState().tailscale) { askedTailscale = false; return true }
        }
        if (Tailscale.inUse) tailscale.gaveUp()
        return false
    }

    /** True if Home Assistant answers there. Sends no login details. */
    private suspend fun reachable(url: String): Boolean = suspendCancellableCoroutine { cont ->
        val call = probe.newCall(Request.Builder().url("$url/api/").build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resume(false)
            override fun onResponse(call: Call, response: Response) =
                response.use { cont.resume(it.code == 200 || it.code == 401) }
        })
    }

    // ---- connection ----

    private suspend fun connect() {
        if (connecting || !wanted || ws != null || !_signedIn.value) return
        connecting = true
        try { open() } finally { connecting = false }
    }

    private suspend fun open() {
        _conn.value = Conn.Connecting
        val base = pickBase()
        if (!wanted) return
        if (base == null) {
            retryLater()
            return
        }
        baseUrl = base
        val token = try {
            accessToken(base)
        } catch (e: IOException) {
            problem("Home Assistant isn't answering. Retrying…")
            return
        }
        if (token == null) {
            signOut()
            _notice.value = "Your Home Assistant sign-in expired. Please sign in again."
            return
        }
        if (!wanted) return
        ws = http.newWebSocket(Request.Builder().url(websocketUrl(base)).build(), Listener(token))
    }

    private fun problem(message: String) {
        if (!wanted) return
        _conn.value = Conn.Problem(message)
        retryLater()
    }

    private fun retryLater() {
        if (!wanted) return
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(retryDelay)
            retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
            connect()
        }
    }

    private inner class Listener(private val token: String) : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            val msg = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
            when (msg["type"]?.jsonPrimitive?.contentOrNull) {
                "auth_required" -> webSocket.send(buildJsonObject {
                    put("type", "auth"); put("access_token", token)
                }.toString())
                "auth_ok" -> {
                    retryDelay = 2_000L
                    _conn.value = Conn.Connected
                    scope.launch { loadLights() }
                    scope.launch { loadCare() }
                }
                "auth_invalid" -> {
                    access = null
                    webSocket.close(1000, null)
                }
                "result" -> {
                    val id = msg["id"]?.jsonPrimitive?.intOrNull ?: return
                    val d = pending.remove(id) ?: return
                    if (msg["success"]?.jsonPrimitive?.booleanOrNull == true) d.complete(msg["result"])
                    else d.completeExceptionally(IOException(
                        msg["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull ?: "Home Assistant error"))
                }
                "event" -> {
                    (msg["event"]?.jsonObject?.get("items") as? JsonArray)?.let {
                        scope.launch { careArrived(it) }
                        return
                    }
                    val newState = msg["event"]?.jsonObject?.get("data")?.jsonObject?.get("new_state") as? JsonObject ?: return
                    val light = parseLight(newState) ?: return
                    if (light.id in tracked) _lights.value = _lights.value + (light.id to light)
                }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = closed(webSocket)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = closed(webSocket)

        private fun closed(webSocket: WebSocket) {
            if (ws !== webSocket) return
            ws = null
            baseUrl = null
            pending.values.forEach { it.completeExceptionally(IOException("Disconnected")) }
            pending.clear()
            scope.launch { if (wanted) problem("Lost the connection. Reconnecting…") }
        }
    }

    private suspend fun command(body: JsonObjectBuilder.() -> Unit): JsonElement? {
        val id = nextId.getAndIncrement()
        val d = CompletableDeferred<JsonElement?>()
        pending[id] = d
        val msg = buildJsonObject { put("id", id); body() }
        if (ws?.send(msg.toString()) != true) {
            pending.remove(id)
            throw IOException("Not connected")
        }
        return withTimeout(10_000) { d.await() }
    }

    private suspend fun loadLights() {
        try {
            val states = command { put("type", "get_states") } as? JsonArray ?: return
            _lights.value = states.mapNotNull { (it as? JsonObject)?.let(::parseLight) }
                .filter { it.id in tracked }
                .associateBy { it.id }
            command { put("type", "subscribe_events"); put("event_type", "state_changed") }
        } catch (e: Exception) {
            _notice.value = "Couldn't load the lights: ${e.message}"
        }
    }

    // ---- actions ----

    private fun lightService(service: String, ids: List<String>, data: JsonObjectBuilder.() -> Unit = {}) {
        scope.launch {
            try {
                command {
                    put("type", "call_service"); put("domain", "light"); put("service", service)
                    putJsonObject("target") { putJsonArray("entity_id") { ids.forEach { add(it) } } }
                    putJsonObject("service_data", data)
                }
            } catch (e: Exception) {
                _notice.value = "That didn't go through: ${e.message}"
            }
        }
    }

    fun toggle(id: String) {
        val l = _lights.value[id] ?: return
        _lights.value = _lights.value + (id to l.copy(on = !l.on)) // feels instant; HA's event confirms it
        lightService(if (l.on) "turn_off" else "turn_on", listOf(id))
    }

    fun setLights(ids: List<String>, on: Boolean) = lightService(if (on) "turn_on" else "turn_off", ids)

    fun setBrightness(id: String, pct: Int) = lightService("turn_on", listOf(id)) { put("brightness_pct", pct) }

    fun setColor(id: String, r: Int, g: Int, b: Int) = lightService("turn_on", listOf(id)) {
        putJsonArray("rgb_color") { add(r); add(g); add(b) }
    }

    fun allOff() {
        _lights.value = _lights.value.mapValues { it.value.copy(on = false) }
        lightService("turn_off", HouseConfig.allLightIds)
    }

    // ---- home care (a to-do list in Home Assistant) ----

    private suspend fun loadCare() {
        try {
            command { put("type", "todo/item/subscribe"); put("entity_id", HouseConfig.CARE_LIST) }
        } catch (e: Exception) {
            _notice.value = "Couldn't load home care: ${e.message}"
        }
    }

    private suspend fun careArrived(items: JsonArray) {
        val tasks = parseTasks(items)
        _care.value = tasks
        prefs.edit().putString(CARE, items.toString()).apply()
        // Ticked off in Home Assistant itself: move repeating jobs to their next date.
        tasks.filter { it.completed && it.repeat != null }.forEach { careSave(it.done(it.lastDone ?: LocalDate.now())) }
    }

    /** Runs in the app's own scope, so leaving the screen doesn't cut a save short. */
    private suspend fun careService(service: String, data: JsonObjectBuilder.() -> Unit): Boolean = scope.async {
        try {
            command {
                put("type", "call_service"); put("domain", "todo"); put("service", service)
                putJsonObject("target") { put("entity_id", HouseConfig.CARE_LIST) }
                putJsonObject("service_data", data)
            }
            true
        } catch (e: Exception) {
            _notice.value = "That wasn't saved: ${e.message}"
            false
        }
    }.await()

    /** Adds the job, or updates it if Home Assistant already has it. */
    suspend fun careSave(t: CareTask): Boolean = careService(if (t.uid == null) "add_item" else "update_item") {
        put("item", t.uid ?: t.title)
        if (t.uid != null) {
            put("rename", t.title)
            put("status", if (t.completed) "completed" else "needs_action")
        }
        put("due_date", t.due?.toString())
        put("description", t.describe().ifEmpty { null })
    }

    suspend fun careDelete(uid: String): Boolean = careService("remove_item") { put("item", uid) }

    /** Adds the starter jobs that aren't there yet, so it's safe to run again. */
    fun careLoadStarter() {
        if (starterJob?.isActive == true) return // a second tap must not add everything twice
        starterJob = scope.launch {
            val have = _care.value.orEmpty().map { it.title }.toSet()
            prefs.edit().putBoolean(STARTER, true).apply()
            val ok = starterTasks(LocalDate.now()).filter { it.title !in have }.all { careSave(it) }
            prefs.edit().putBoolean(STARTER, !ok).apply()
            _starterPending.value = !ok
        }
    }
    private var starterJob: Job? = null

    /** For the morning reminder: refresh over a connection that's already there. Never starts Tailscale. */
    suspend fun refreshCareQuietly() {
        if (!_signedIn.value || ws != null) return
        val base = when (chooseRoute(tailscale.netState())) {
            Route.HOME -> HouseConfig.HA_HOME
            Route.TAILSCALE, Route.EITHER -> HouseConfig.HA_TAILSCALE
            else -> return
        }
        val token = accessToken(base) ?: return
        val body = buildJsonObject { put("entity_id", HouseConfig.CARE_LIST) }.toString()
            .toRequestBody("application/json".toMediaType())
        val items = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url("$base/api/services/todo/get_items?return_response")
                .header("Authorization", "Bearer $token").post(body).build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val all = Json.parseToJsonElement(r.body!!.string()).jsonObject["service_response"]?.jsonObject
                all?.get(HouseConfig.CARE_LIST)?.jsonObject?.get("items") as? JsonArray
            }
        } ?: return
        _care.value = parseTasks(items)
        prefs.edit().putString(CARE, items.toString()).apply()
    }

    // ---- camera ----

    suspend fun snapshot(): ImageBitmap? {
        val base = baseUrl ?: return null
        val token = accessToken(base) ?: return null
        return withContext(Dispatchers.IO) {
            val req = Request.Builder().url("$base/api/camera_proxy/${HouseConfig.DOOR_CAMERA}")
                .header("Authorization", "Bearer $token").build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val bytes = r.body!!.bytes()
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    }

    /** A short-lived HLS address for the door camera. */
    suspend fun streamUrl(): String? {
        val res = command {
            put("type", "camera/stream"); put("entity_id", HouseConfig.DOOR_CAMERA); put("format", "hls")
        } as? JsonObject ?: return null
        val path = (res["url"] as? JsonPrimitive)?.contentOrNull ?: return null
        return if (path.startsWith("http")) path else baseUrl + path
    }

    private companion object {
        const val REFRESH = "refresh_token"
        const val CARE = "care_items"
        const val STARTER = "care_starter_pending"
    }
}
