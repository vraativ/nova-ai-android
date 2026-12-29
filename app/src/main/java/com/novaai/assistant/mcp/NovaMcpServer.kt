package com.novaai.assistant.mcp

import com.novaai.assistant.BuildConfig
import com.novaai.assistant.automation.ScreenControlBridge
import com.novaai.assistant.core.NovaPreferences
import com.novaai.assistant.memory.NovaMemoryDb
import com.novaai.assistant.voice.GeminiLiveEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Lightweight local loopback MCP bridge (127.0.0.1:8789..8799/mcp).
 * Speaks Streamable HTTP JSON-RPC 2.0 secured with a rotatable Bearer token.
 * Strictly bound to loopback (127.0.0.1) so nothing is exposed to external networks.
 */
class NovaMcpServer(
    private val prefs: NovaPreferences,
    private val memoryDb: NovaMemoryDb,
    private val screenBridge: ScreenControlBridge,
    private val liveEngine: GeminiLiveEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _endpointUrl = MutableStateFlow("Not running")
    val endpointUrl: StateFlow<String> = _endpointUrl.asStateFlow()

    private val _lastRequestSummary = MutableStateFlow("No MCP requests yet")
    val lastRequestSummary: StateFlow<String> = _lastRequestSummary.asStateFlow()

    fun start(): Boolean {
        if (_isRunning.value) return true
        val loopback = InetAddress.getByName("127.0.0.1")
        for (port in 8789..8799) {
            try {
                val socket = ServerSocket(port, 16, loopback)
                serverSocket = socket
                _endpointUrl.value = "http://127.0.0.1:$port/mcp"
                _isRunning.value = true
                acceptJob = scope.launch {
                    while (isActive && !socket.isClosed) {
                        val client = try {
                            socket.accept()
                        } catch (_: Throwable) {
                            break
                        }
                        launch { handleClient(client) }
                    }
                }
                return true
            } catch (_: Throwable) {
                // Try next port
            }
        }
        _endpointUrl.value = "Ports 8789-8799 busy"
        return false
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        _isRunning.value = false
        _endpointUrl.value = "Not running"
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 5000
            val input = BufferedInputStream(sock.getInputStream())
            val output = BufferedOutputStream(sock.getOutputStream())

            val headerBytes = StringBuilder()
            var prev = -1
            var matched = 0
            while (matched < 4) {
                val b = input.read()
                if (b == -1) return
                headerBytes.append(b.toChar())
                if ((matched == 0 || matched == 2) && b == '\r'.code) matched++
                else if ((matched == 1 || matched == 3) && b == '\n'.code) matched++
                else matched = if (b == '\r'.code) 1 else 0
                prev = b
                if (headerBytes.length > 16_384) return
            }

            val lines = headerBytes.toString().split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) return
            val requestParts = lines.first().split(" ")
            if (requestParts.size < 2) return
            val method = requestParts[0]
            val path = requestParts[1]

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val idx = lines[i].indexOf(':')
                if (idx > 0) {
                    headers[lines[i].substring(0, idx).trim().lowercase()] =
                        lines[i].substring(idx + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val bodyBytes = ByteArray(contentLength.coerceIn(0, 1_000_000))
            var readTotal = 0
            while (readTotal < bodyBytes.size) {
                val n = input.read(bodyBytes, readTotal, bodyBytes.size - readTotal)
                if (n <= 0) break
                readTotal += n
            }
            val body = String(bodyBytes, 0, readTotal, Charsets.UTF_8)

            // Verify Bearer token
            val auth = headers["authorization"].orEmpty()
            val expected = "Bearer ${prefs.getMcpToken()}"
            if (auth != expected) {
                writeJson(
                    output,
                    401,
                    "Unauthorized",
                    JSONObject().put("error", "Invalid or missing Bearer token").toString()
                )
                return
            }

            if (path.startsWith("/health")) {
                writeJson(
                    output,
                    200,
                    "OK",
                    JSONObject()
                        .put("ok", true)
                        .put("app", "Nova AI")
                        .put("flavor", BuildConfig.FLAVOR)
                        .toString()
                )
                return
            }

            if (method != "POST" || !path.startsWith("/mcp")) {
                writeJson(output, 404, "Not Found", JSONObject().put("error", "Use POST /mcp").toString())
                return
            }

            val responseJson = handleJsonRpc(body)
            writeJson(output, 200, "OK", responseJson.toString())
        }
    }

    private fun handleJsonRpc(body: String): JSONObject {
        val req = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return rpcError(JSONObject.NULL, -32700, "Parse error")
        }
        val id = req.opt("id") ?: JSONObject.NULL
        val rpcMethod = req.optString("method")
        val params = req.optJSONObject("params") ?: JSONObject()
        _lastRequestSummary.value = "MCP: $rpcMethod"

        return when (rpcMethod) {
            "initialize" -> rpcResult(
                id,
                JSONObject()
                    .put("protocolVersion", "2025-03-26")
                    .put("capabilities", JSONObject().put("tools", JSONObject()))
                    .put(
                        "serverInfo",
                        JSONObject()
                            .put("name", "nova-ai-bridge")
                            .put("version", BuildConfig.VERSION_NAME)
                    )
            )

            "tools/list" -> rpcResult(id, JSONObject().put("tools", listTools()))

            "tools/call" -> {
                val toolName = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                val text = executeMcpTool(toolName, args)
                rpcResult(
                    id,
                    JSONObject().put(
                        "content",
                        JSONArray().put(JSONObject().put("type", "text").put("text", text))
                    )
                )
            }

            else -> rpcError(id, -32601, "Method not found: $rpcMethod")
        }
    }

    private fun listTools(): JSONArray = JSONArray()
        .put(mcpTool("nova.status", "Return Nova AI status, flavor, and voice state."))
        .put(mcpTool("nova.memory.list", "List saved non-sensitive SQLite memory facts."))
        .put(mcpTool("nova.memory.save", "Save a fact (key, value) into SQLite memory."))
        .put(mcpTool("nova.screen.read", "Read visible screen controls (sideload flavor)."))
        .put(mcpTool("nova.screen.tap", "Tap a visible control by English or Hindi text (target)."))
        .put(mcpTool("nova.say", "Send a text prompt into the Nova AI session (text)."))

    private fun mcpTool(name: String, description: String): JSONObject =
        JSONObject()
            .put("name", name)
            .put("description", description)
            .put("inputSchema", JSONObject().put("type", "object"))

    private fun executeMcpTool(name: String, args: JSONObject): String {
        return when (name) {
            "nova.status" -> JSONObject()
                .put("flavor", BuildConfig.FLAVOR)
                .put("voiceState", liveEngine.voiceState.value.name)
                .put("screenControlSupported", screenBridge.isSupported())
                .put("screenControlEnabled", screenBridge.isEnabled())
                .put("model", prefs.getModel())
                .toString()

            "nova.memory.list" -> memoryDb.listFacts(args.optString("query"))
                .joinToString("\n") { "${it.key}: ${it.value}" }
                .ifEmpty { "No saved facts yet." }

            "nova.memory.save" -> memoryDb.saveFact(
                args.optString("key"),
                args.optString("value")
            ).second

            "nova.screen.read" -> screenBridge.readScreenNodes()
                .joinToString("\n") { "[${it.number}] ${it.label}" }
                .ifEmpty { "No nodes read (Accessibility off or VoiceLite flavor)." }

            "nova.screen.tap" -> screenBridge.tapByVoiceText(args.optString("target")) {
                // MCP calls never bypass human confirmation
            }

            "nova.say" -> {
                val text = args.optString("text")
                liveEngine.sendTextPrompt(text)
                "Delivered prompt to Nova AI: $text"
            }

            else -> "Unknown MCP tool: $name"
        }
    }

    private fun rpcResult(id: Any, result: JSONObject): JSONObject =
        JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)

    private fun rpcError(id: Any, code: Int, message: String): JSONObject =
        JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("error", JSONObject().put("code", code).put("message", message))

    private fun writeJson(out: BufferedOutputStream, code: Int, status: String, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val header =
            "HTTP/1.1 $code $status\r\n" +
                "Content-Type: application/json; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }
}
