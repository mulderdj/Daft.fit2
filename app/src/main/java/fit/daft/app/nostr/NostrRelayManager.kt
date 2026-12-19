package fit.daft.app.nostr

import android.util.Base64
import fit.daft.app.data.NostrFeedEventEntity
import fit.daft.app.data.NostrFollowEntity
import fit.daft.app.data.NostrRelayEntity
import fit.daft.app.data.RideRecordEntity
import fit.daft.app.security.KeystoreVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class NostrIdentityState(
    val hasIdentity: Boolean = false,
    val pubkeyHex: String? = null,
    val npub: String? = null,
    val isRefreshingFeed: Boolean = false,
    val connectedRelayCount: Int = 0,
    val lastStatus: String? = null,
)

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = "DAFT_ENCRYPTED_BACKUP_V1",
    val pubkeyHex: String,
    val createdAtMs: Long,
    val cipherBase64: String,
)

/**
 * Manages Keystore-backed Nostr identity, live WSS relay publishing/subscriptions,
 * and AES-256-GCM encrypted training backups.
 */
class NostrRelayManager(private val vault: KeystoreVault) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _identity = MutableStateFlow(loadIdentity())
    val identity: StateFlow<NostrIdentityState> = _identity.asStateFlow()

    private fun loadIdentity(): NostrIdentityState {
        val pub = vault.getString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX)
        return if (!pub.isNullOrBlank()) {
            NostrIdentityState(
                hasIdentity = true,
                pubkeyHex = pub,
                npub = runCatching { NostrCrypto.encodeNpub(pub) }.getOrNull(),
            )
        } else {
            NostrIdentityState()
        }
    }

    fun generateIdentity(): NostrIdentityState {
        val privHex = NostrCrypto.generatePrivateKeyHex()
        val pubHex = NostrCrypto.derivePublicKeyHex(privHex)
        vault.putString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX, privHex)
        vault.putString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX, pubHex)
        val next = NostrIdentityState(
            hasIdentity = true,
            pubkeyHex = pubHex,
            npub = NostrCrypto.encodeNpub(pubHex),
            lastStatus = "Generated new hardware-encrypted Nostr identity",
        )
        _identity.value = next
        return next
    }

    fun importPrivateKey(input: String): Result<NostrIdentityState> = runCatching {
        val privHex = NostrCrypto.decodeKeyInputToHex(input, "nsec")
        val pubHex = NostrCrypto.derivePublicKeyHex(privHex)
        vault.putString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX, privHex)
        vault.putString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX, pubHex)
        val next = NostrIdentityState(
            hasIdentity = true,
            pubkeyHex = pubHex,
            npub = NostrCrypto.encodeNpub(pubHex),
            lastStatus = "Imported Nostr identity into Keystore vault",
        )
        _identity.value = next
        next
    }

    fun exportNsec(): String? {
        val priv = vault.getString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX) ?: return null
        return runCatching { NostrCrypto.encodeNsec(priv) }.getOrNull()
    }

    fun clearIdentity() {
        vault.remove(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX, KeystoreVault.KEY_NOSTR_PUBKEY_HEX)
        _identity.value = NostrIdentityState(lastStatus = "Cleared local Nostr identity")
    }

    private fun signEventJson(
        kind: Int,
        tags: List<List<String>>,
        content: String,
    ): Pair<String, String> {
        val priv = vault.getString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX)
            ?: error("Generate or import a Nostr identity in Settings first.")
        val pub = vault.getString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX) ?: NostrCrypto.derivePublicKeyHex(priv)
        val createdAt = System.currentTimeMillis() / 1000L

        val tagsJson = buildJsonArray {
            tags.forEach { tag ->
                add(buildJsonArray { tag.forEach { add(JsonPrimitive(it)) } })
            }
        }
        val canonical = buildJsonArray {
            add(JsonPrimitive(0))
            add(JsonPrimitive(pub))
            add(JsonPrimitive(createdAt))
            add(JsonPrimitive(kind))
            add(tagsJson)
            add(JsonPrimitive(content))
        }.toString()

        val idBytes = NostrCrypto.sha256(canonical.toByteArray(Charsets.UTF_8))
        val idHex = NostrCrypto.toHex(idBytes)
        val sigHex = NostrCrypto.signBip340(idBytes, priv)

        val eventObj = buildJsonObject {
            put("id", idHex)
            put("pubkey", pub)
            put("created_at", createdAt)
            put("kind", kind)
            put("tags", tagsJson)
            put("content", content)
            put("sig", sigHex)
        }
        val frame = buildJsonArray {
            add(JsonPrimitive("EVENT"))
            add(eventObj)
        }.toString()
        return idHex to frame
    }

    suspend fun publishRideSummary(
        ride: RideRecordEntity,
        relays: List<NostrRelayEntity>,
    ): Result<String> = withContext(Dispatchers.IO) {
        val writeRelays = relays.filter { it.writeEnabled && it.url.startsWith("wss://") }
        if (writeRelays.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Add at least one wss:// relay in Settings."))
        }
        runCatching {
            val mins = (ride.durationSec / 60.0).roundToInt()
            val summary = buildString {
                append("${ride.name} — ${mins}m")
                if (ride.distanceKm > 0) append(" · ${"%.1f".format(ride.distanceKm)} km")
                if (ride.normalizedPower > 0) append(" · ${ride.normalizedPower} W NP")
                if (ride.tss > 0) append(" · ${ride.tss.roundToInt()} TSS")
                if (ride.notes.isNotBlank()) append("\n${ride.notes.take(180)}")
                append("\n#daftfit #cycling")
            }
            val tags = listOf(
                listOf("t", "daftfit"),
                listOf("t", "cycling"),
                listOf(
                    "daft",
                    ride.name.take(80),
                    ride.durationSec.toString(),
                    ride.avgPower.toString(),
                    ride.normalizedPower.toString(),
                    ride.tss.roundToInt().toString(),
                    "%.2f".format(ride.distanceKm),
                ),
            )
            val (eventId, frame) = signEventJson(kind = 1, tags = tags, content = summary)
            var accepted = 0
            for (relay in writeRelays) {
                if (sendEventToRelay(relay.url, frame)) accepted++
            }
            if (accepted == 0) error("Could not reach any configured Nostr relay.")
            _identity.update {
                it.copy(
                    connectedRelayCount = accepted,
                    lastStatus = "Published ride to $accepted/${writeRelays.size} relays",
                )
            }
            eventId
        }
    }

    suspend fun publishCustomEvent(
        kind: Int,
        tags: List<List<String>>,
        content: String,
        relays: List<NostrRelayEntity>,
    ): Result<Pair<String, Int>> = withContext(Dispatchers.IO) {
        val writeRelays = relays.filter { it.writeEnabled && it.url.startsWith("wss://") }
        if (writeRelays.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Add at least one wss:// relay in Settings."))
        }
        runCatching {
            val (eventId, frame) = signEventJson(kind = kind, tags = tags, content = content)
            var accepted = 0
            for (relay in writeRelays) {
                if (sendEventToRelay(relay.url, frame)) accepted++
            }
            if (accepted == 0) error("No configured Nostr relay acknowledged the event.")
            eventId to accepted
        }
    }

    suspend fun fetchFollowingFeed(
        follows: List<NostrFollowEntity>,
        relays: List<NostrRelayEntity>,
    ): Result<List<NostrFeedEventEntity>> = withContext(Dispatchers.IO) {
        val readRelays = relays.filter { it.readEnabled && it.url.startsWith("wss://") }
        if (readRelays.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No wss:// read relays configured."))
        }
        _identity.update { it.copy(isRefreshingFeed = true) }
        val aliasByPub = follows.associate { it.pubkeyHex to it.alias }
        val myPub = vault.getString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX)
        val authors = (follows.map { it.pubkeyHex } + listOfNotNull(myPub)).distinct()

        val collected = LinkedHashMap<String, NostrFeedEventEntity>()
        var reachable = 0

        for (relay in readRelays) {
            val events = queryRelay(relay.url, authors, aliasByPub)
            if (events != null) {
                reachable++
                events.forEach { ev -> collected[ev.eventId] = ev }
            }
        }

        val sorted = collected.values.sortedByDescending { it.createdAtSec }
        _identity.update {
            it.copy(
                isRefreshingFeed = false,
                connectedRelayCount = reachable,
                lastStatus = "Refreshed from $reachable/${readRelays.size} relays (${sorted.size} rides)",
            )
        }
        Result.success(sorted)
    }

    private fun sendEventToRelay(url: String, frame: String): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val ws = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(frame)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (text.contains("\"OK\"")) {
                        ok = text.contains("true")
                        latch.countDown()
                        webSocket.close(1000, "done")
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    latch.countDown()
                }
            },
        )
        latch.await(6, TimeUnit.SECONDS)
        ws.close(1000, "timeout")
        return ok
    }

    private fun queryRelay(
        url: String,
        authors: List<String>,
        aliasByPub: Map<String, String>,
    ): List<NostrFeedEventEntity>? {
        val latch = CountDownLatch(1)
        val subId = "daft-${UUID.randomUUID().toString().take(8)}"
        val list = mutableListOf<NostrFeedEventEntity>()
        var opened = false

        val filter = buildJsonObject {
            put("kinds", buildJsonArray { add(JsonPrimitive(1)) })
            put("#t", buildJsonArray { add(JsonPrimitive("daftfit")) })
            if (authors.isNotEmpty()) {
                put("authors", buildJsonArray { authors.forEach { add(JsonPrimitive(it)) } })
            }
            put("limit", 25)
        }
        val reqFrame = buildJsonArray {
            add(JsonPrimitive("REQ"))
            add(JsonPrimitive(subId))
            add(filter)
        }.toString()

        val ws = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened = true
                    webSocket.send(reqFrame)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching {
                        val arr = json.parseToJsonElement(text).jsonArray
                        when (arr.getOrNull(0)?.jsonPrimitive?.contentOrNull) {
                            "EVENT" -> {
                                val evObj = arr.getOrNull(2)?.jsonObject ?: return
                                parseRideEvent(evObj, url, aliasByPub)?.let { list.add(it) }
                            }
                            "EOSE" -> {
                                webSocket.send("""["CLOSE","$subId"]""")
                                webSocket.close(1000, "eose")
                                latch.countDown()
                            }
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    latch.countDown()
                }
            },
        )
        latch.await(5, TimeUnit.SECONDS)
        ws.close(1000, "done")
        return if (opened) list else null
    }

    private fun parseRideEvent(
        obj: kotlinx.serialization.json.JsonObject,
        relayUrl: String,
        aliasByPub: Map<String, String>,
    ): NostrFeedEventEntity? {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val pub = obj["pubkey"]?.jsonPrimitive?.contentOrNull ?: return null
        val createdAt = obj["created_at"]?.jsonPrimitive?.longOrNull ?: return null
        val content = obj["content"]?.jsonPrimitive?.contentOrNull.orEmpty().take(500)
        val tags = obj["tags"] as? JsonArray
        val daftTag = tags?.firstOrNull { el ->
            (el as? JsonArray)?.firstOrNull()?.jsonPrimitive?.contentOrNull == "daft"
        } as? JsonArray

        val rideName = daftTag?.getOrNull(1)?.jsonPrimitive?.contentOrNull
            ?: content.lineSequence().firstOrNull()?.take(60)
            ?: "DAFT.fit Ride"
        val durationSec = daftTag?.getOrNull(2)?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
        val avgPower = daftTag?.getOrNull(3)?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
        val np = daftTag?.getOrNull(4)?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: avgPower
        val tss = daftTag?.getOrNull(5)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0
        val distKm = daftTag?.getOrNull(6)?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0

        val authorLabel = aliasByPub[pub]
            ?: runCatching { NostrCrypto.encodeNpub(pub).take(14) + "…" }.getOrDefault(pub.take(10))

        return NostrFeedEventEntity(
            eventId = id,
            pubkeyHex = pub,
            authorName = authorLabel,
            createdAtSec = createdAt,
            rideName = rideName,
            summaryText = content,
            durationSec = durationSec,
            avgPower = avgPower,
            normalizedPower = np,
            tss = tss,
            distanceKm = distKm,
            relayUrl = relayUrl,
        )
    }

    // -------------------------------------------------------------------------
    // Encrypted Backup (AES-256-GCM keyed from Nostr identity in Keystore)
    // -------------------------------------------------------------------------

    fun encryptBackupEnvelope(snapshotJson: String): Result<String> = runCatching {
        val privHex = vault.getString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX)
            ?: generateIdentity().let { vault.getString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX)!! }
        val pubHex = vault.getString(KeystoreVault.KEY_NOSTR_PUBKEY_HEX) ?: NostrCrypto.derivePublicKeyHex(privHex)
        val aesKey = KeystoreVault.deriveBackupKeyFromSecret(NostrCrypto.fromHex(privHex))
        val cipherBlob = KeystoreVault.encryptWithRawKey(snapshotJson.toByteArray(Charsets.UTF_8), aesKey)
        val envelope = EncryptedBackupEnvelope(
            pubkeyHex = pubHex,
            createdAtMs = System.currentTimeMillis(),
            cipherBase64 = Base64.encodeToString(cipherBlob, Base64.NO_WRAP),
        )
        json.encodeToString(envelope)
    }

    fun decryptBackupEnvelope(envelopeJson: String): Result<String> = runCatching {
        val privHex = vault.getString(KeystoreVault.KEY_NOSTR_PRIVKEY_HEX)
            ?: error("Import the Nostr private key (nsec) that created this backup first.")
        val envelope = json.decodeFromString<EncryptedBackupEnvelope>(envelopeJson)
        require(envelope.format == "DAFT_ENCRYPTED_BACKUP_V1") { "Unsupported backup file format" }
        val aesKey = KeystoreVault.deriveBackupKeyFromSecret(NostrCrypto.fromHex(privHex))
        val blob = Base64.decode(envelope.cipherBase64, Base64.NO_WRAP)
        String(KeystoreVault.decryptWithRawKey(blob, aesKey), Charsets.UTF_8)
    }

    suspend fun publishEncryptedBackupToRelays(
        envelopeJson: String,
        relays: List<NostrRelayEntity>,
    ): Result<Int> = withContext(Dispatchers.IO) {
        val writeRelays = relays.filter { it.writeEnabled && it.url.startsWith("wss://") }
        if (writeRelays.isEmpty()) return@withContext Result.failure(IllegalStateException("No write relays configured."))
        runCatching {
            val (_, frame) = signEventJson(
                kind = 30078,
                tags = listOf(listOf("d", "daft.fit-encrypted-backup-v1")),
                content = envelopeJson,
            )
            var count = 0
            writeRelays.forEach { if (sendEventToRelay(it.url, frame)) count++ }
            if (count == 0) error("Failed to upload encrypted backup to relays.")
            count
        }
    }
}
