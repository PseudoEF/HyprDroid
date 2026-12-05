package dev.hyprdroid.launcher.packages

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.math.ec.rfc8032.Ed25519
import org.json.JSONObject

/**
 * [keyId]/[publicKey] sign every catalogue accepted from the network. [retired] keys (id to key) only
 * read what this device already stored under them: the cached catalogue and installation proofs.
 * A catalogue signed by a retired key is never accepted as an update.
 */
internal data class PackageRepositoryTrust(
    val keyId: String,
    val publicKey: String,
    val minimumRevision: Int,
    val retired: Map<String, String> = emptyMap(),
) {
    init {
        require(minimumRevision > 0)
        require((retired.keys + keyId).all { it.matches(Regex("[a-z0-9-]{1,64}")) && it != AndroidPackages.SAMPLE_KEY_ID })
        require(keyId !in retired)
    }
}

/** Same published bytes: a re-signed entry (publisher key rotation) is not a substitution. */
internal fun CatalogPackage.sameContent(other: CatalogPackage) =
    manifest == other.manifest && sha256 == other.sha256 && downloadUrl == other.downloadUrl

/** Network catalogue and artifact transport only. Installation stays in HyprPackageManager. */
internal class SignedPackageRepository(
    private val trust: PackageRepositoryTrust?,
    private val cache: File,
    private val download: PackageDownload,
    private val reservedIds: Set<String>,
    private val catalogUrl: String = CATALOG_URL,
) : PackageCatalog, PackageArtifactSource {
    override val description = "PseudoEF/HyprDroid-Packages"
    private var cached: Snapshot? = null

    @Synchronized
    fun status(): String {
        if (trust == null) return tr(R.string.msg_publisher_key_not_approved, description)
        val revision = load()?.revision ?: return tr(R.string.msg_catalog_not_loaded_yet, description)
        return tr(R.string.msg_revision, description, revision)
    }

    @Synchronized
    override fun packages(): List<CatalogPackage> =
        load()?.records.orEmpty().values.filter { it.active }.map { it.entry }

    @Synchronized
    fun refresh(): Int {
        requireTrust()
        val previous = load()
        val bytes = download.read(catalogUrl, ENVELOPE_LIMIT)
        val next = decode(bytes, current = true)
        if (previous != null) {
            if (next.revision < previous.revision ||
                next.revision == previous.revision && !next.payload.contentEquals(previous.payload)
            ) throw PackageException(tr(R.string.msg_catalog_revision_rollback_or_substitutio))
            if (next.revision == previous.revision) return next.revision
            for ((id, old) in previous.records) {
                val replacement = next.records[id] ?: throw PackageException(tr(R.string.msg_the_catalog_lost_the_entry, id))
                if (replacement.entry.manifest.version < old.entry.manifest.version ||
                    replacement.entry.manifest.version == old.entry.manifest.version &&
                    (!replacement.entry.sameContent(old.entry) || !old.active && replacement.active)
                ) throw PackageException(tr(R.string.msg_rollback_or_substitution_of_version_dete, id))
            }
        }
        checkDirectoryCreated(checkNotNull(cache.parentFile))
        val staged = Files.createTempFile(cache.parentFile!!.toPath(), "catalog-", ".tmp")
        try {
            staged.toFile().outputStream().use { it.write(bytes); it.fd.sync() }
            Files.move(staged, cache.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            deletePackageStaging(staged.toFile())
        }
        cached = next
        return next.revision
    }

    @Synchronized
    override fun open(entry: CatalogPackage) = (load()?.records?.get(entry.manifest.id)).let { record ->
        if (record?.active != true || record.entry != entry) {
            throw PackageException(tr(R.string.msg_the_package_is_no_longer_allowed_by_the))
        }
        download.read(checkNotNull(entry.downloadUrl), ARCHIVE_LIMIT).inputStream()
    }

    @Synchronized
    fun signedEvidence(entry: CatalogPackage): ByteArray {
        val snapshot = load() ?: throw PackageException(tr(R.string.msg_no_verified_network_catalog))
        val record = snapshot.records[entry.manifest.id]
        if (record?.active != true || record.entry != entry) {
            throw PackageException(tr(R.string.msg_the_package_is_not_allowed_by_the_curren))
        }
        return snapshot.envelope.copyOf()
    }

    @Synchronized
    fun verifyEvidence(manifest: PackageManifest, bytes: ByteArray): CatalogPackage {
        val proof = decode(bytes)
        val record = proof.records[manifest.id]
        val latest = load()?.records?.get(manifest.id)
        val installed = record?.entry
        if (record?.active != true || installed?.manifest != manifest || latest?.active != true ||
            latest.entry.manifest.version < manifest.version ||
            latest.entry.manifest.version == manifest.version && !latest.entry.sameContent(installed)
        ) throw PackageException(tr(R.string.msg_the_installed_version_is_not_confirmed_b))
        // Same bytes: the current entry carries the current key and signature. An older installed version
        // keeps its own signed record until the user updates it or the catalogue revokes the package.
        return if (latest.entry.sameContent(installed)) latest.entry else installed
    }

    private fun load(): Snapshot? {
        if (trust == null || !cache.exists()) return null
        return cached ?: decode(cache.inputStream().use { readPackageBytes(it, ENVELOPE_LIMIT) })
            .also { cached = it }
    }

    private fun requireTrust() = trust ?: throw PackageException(tr(R.string.msg_the_github_repository_public_key_is_not))

    /** [current] = a network update: only the current key and the pinned minimum revision count. */
    private fun decode(bytes: ByteArray, current: Boolean = false): Snapshot = packageMetadata(tr(R.string.msg_the_signed_catalog_is_corrupted)) {
        val pinned = requireTrust()
        if (bytes.size > ENVELOPE_LIMIT) throw PackageException(tr(R.string.msg_catalog_is_too_large))
        val envelope = parsePackageJson(bytes)
        envelope.requireFields("keyId", "payload", "signature")
        val keyId = envelope.requiredString("keyId")
        val publicKey = when {
            keyId == pinned.keyId -> pinned.publicKey
            !current -> pinned.retired[keyId]
            else -> null
        } ?: throw PackageException(tr(R.string.msg_unknown_catalog_key))
        val payload = try {
            Base64.getDecoder().decode(envelope.requiredString("payload"))
        } catch (_: IllegalArgumentException) {
            throw PackageException(tr(R.string.msg_invalid_catalog_base64))
        }
        if (payload.size > PAYLOAD_LIMIT) throw PackageException(tr(R.string.msg_catalog_is_too_large))
        val signature = envelope.requiredString("signature").decodeHex(64)
        val key = Ed25519PublicKeyParameters(publicKey.decodeHex(32), 0)
        val message = DOMAIN.toByteArray() + payload
        if (!key.verify(Ed25519.Algorithm.Ed25519, null, message, 0, message.size, signature, 0)) {
            throw PackageException(tr(R.string.msg_catalog_ed25519_signature_is_invalid))
        }
        val json = parsePackageJson(payload)
        json.requireFields("schemaVersion", "repository", "revision", "packages")
        if (json.get("schemaVersion") != 1 || json.requiredString("repository") != REPOSITORY) {
            throw PackageException(tr(R.string.msg_unknown_catalog_schema_or_identifier))
        }
        val revision = json.get("revision") as? Int ?: throw PackageException(tr(R.string.msg_invalid_catalog_revision))
        if (keyId == pinned.keyId && revision < pinned.minimumRevision) throw PackageException(tr(R.string.msg_revision_is_lower_than_the_one_pinned_in))
        val entries = json.getJSONArray("packages")
        if (entries.length() > 64) throw PackageException(tr(R.string.msg_the_catalog_contains_too_many_packages))
        val records = linkedMapOf<String, Record>()
        for (index in 0 until entries.length()) {
            val item = entries.getJSONObject(index)
            item.requireFields("manifest", "sha256", "signature", "url", "status")
            val manifest = PackageManifest.decode(item.getJSONObject("manifest"))
            if (manifest.id in records || manifest.id in reservedIds) throw PackageException(tr(R.string.msg_package_id_conflict))
            val digest = item.requiredString("sha256").also { it.decodeHex(32) }
            val artifactSignature = item.requiredString("signature").also { it.decodeHex(64) }
            val url = item.requiredString("url")
            val filename = "${manifest.id}-${manifest.version}.hyp"
            if (url != "$RELEASE_ROOT/${manifest.id}-v${manifest.version}/$filename") {
                throw PackageException(tr(R.string.msg_package_address_is_outside_github_releas))
            }
            val active = when (item.requiredString("status")) {
                "active" -> true
                "revoked" -> false
                else -> throw PackageException(tr(R.string.msg_unknown_package_status))
            }
            records[manifest.id] = Record(CatalogPackage(manifest, digest, artifactSignature, keyId, url), active)
        }
        Snapshot(revision, payload, records, bytes.copyOf())
    }

    private fun JSONObject.requireFields(vararg fields: String) {
        if (keys().asSequence().toSet() != fields.toSet()) throw PackageException(tr(R.string.msg_invalid_catalog_fields))
    }

    private data class Record(val entry: CatalogPackage, val active: Boolean)
    private data class Snapshot(val revision: Int, val payload: ByteArray, val records: Map<String, Record>, val envelope: ByteArray)

    companion object {
        const val REPOSITORY = "PseudoEF/HyprDroid-Packages"
        const val RELEASE_ROOT = "https://github.com/$REPOSITORY/releases/download"
        const val CATALOG_V2_URL = "$RELEASE_ROOT/catalog-v2/catalog.json"
        const val CATALOG_URL = "$RELEASE_ROOT/catalog-v1/catalog.json"
        const val DOMAIN = "HyprDroid catalog v1\n"
        private const val ENVELOPE_LIMIT = 128 * 1024
        private const val PAYLOAD_LIMIT = 64 * 1024
        private const val ARCHIVE_LIMIT = 8 * 1024 * 1024
    }
}
