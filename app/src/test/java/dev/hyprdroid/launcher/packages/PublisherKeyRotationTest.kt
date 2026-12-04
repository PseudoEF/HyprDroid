package dev.hyprdroid.launcher.packages

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Publisher key rotation: stored data stays readable, updates need the new key, bytes may not change. */
class PublisherKeyRotationTest {
    @get:Rule val folder = TemporaryFolder()
    private val old = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val new = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private val requests = mutableMapOf<String, ByteArray>()
    private val download = PackageDownload { url, limit ->
        val bytes = requests[url] ?: throw IOException("offline")
        if (bytes.size > limit) throw PackageException("oversized")
        bytes
    }
    private val oldTrust = PackageRepositoryTrust("fixture-v1", old.hex(), 1)
    private val newTrust = PackageRepositoryTrust("fixture-v2", new.hex(), 2, retired = mapOf("fixture-v1" to old.hex()))

    @Test
    fun rotatedKeyKeepsStoredDataAndRejectsOldSignaturesAndChangedBytes() {
        val cache = folder.newFolder().resolve("catalog.json")
        val archive = archive("-- tile")
        val manifest = manifest()
        offer("fixture-v1", old, 1, archive)
        val before = SignedPackageRepository(oldTrust, cache, download, emptySet())
        assertEquals(1, before.refresh())
        val proof = before.signedEvidence(before.packages().single())

        val after = SignedPackageRepository(newTrust, cache, download, emptySet())
        assertEquals(listOf(manifest), after.packages().map { it.manifest })
        assertEquals("fixture-v1", after.verifyEvidence(manifest, proof).keyId)

        offer("fixture-v1", old, 2, archive)
        assertThrows(PackageException::class.java) { after.refresh() }

        offer("fixture-v2", new, 2, archive)
        assertEquals(2, after.refresh())
        val confirmed = after.verifyEvidence(manifest, proof)
        assertEquals("fixture-v2", confirmed.keyId)
        assertEquals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(archive)), confirmed.sha256)

        offer("fixture-v2", new, 3, archive("-- substituted"))
        assertThrows(PackageException::class.java) { after.refresh() }
    }

    @Test
    fun installedOlderVersionStaysConfirmedWhenTheCatalogueMovesOn() {
        val cache = folder.newFolder().resolve("catalog.json")
        offer("fixture-v2", new, 2, archive("-- tile"))
        val repo = SignedPackageRepository(newTrust, cache, download, emptySet())
        assertEquals(2, repo.refresh())
        val proof = repo.signedEvidence(repo.packages().single())
        offer("fixture-v2", new, 3, archive("-- tile 1.1", "1.1.0"), "1.1.0")
        assertEquals(3, repo.refresh())
        val confirmed = repo.verifyEvidence(manifest(), proof)
        assertEquals("1.0.0", confirmed.manifest.version.toString())
        assertThrows(PackageException::class.java) { repo.verifyEvidence(manifest("1.1.0"), proof) }
    }

    @Test
    fun currentKeyStillEnforcesTheMinimumRevision() {
        offer("fixture-v2", new, 1, archive("-- tile"))
        assertThrows(PackageException::class.java) {
            SignedPackageRepository(newTrust, folder.newFolder().resolve("catalog.json"), download, emptySet()).refresh()
        }
    }

    private fun manifest(version: String = "1.0.0") = PackageManifest("hello-tile", PackageVersion.parse(version), 1, "lua", "main.lua", setOf("ui.tile"), emptyMap())

    private fun archive(source: String, version: String = "1.0.0") = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            for ((name, text) in listOf("manifest.json" to manifest(version).encode().toString(), "main.lua" to source)) {
                zip.putNextEntry(ZipEntry(name)); zip.write(text.encodeToByteArray()); zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun offer(keyId: String, signer: KeyPair, revision: Int, archive: ByteArray, version: String = "1.0.0") {
        val url = "${SignedPackageRepository.RELEASE_ROOT}/hello-tile-v$version/hello-tile-$version.hyp"
        val record = JSONObject().put("manifest", manifest(version).encode()).put("url", url).put("status", "active")
            .put("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(archive)))
            .put("signature", signer.sign(archive))
        val payload = JSONObject().put("schemaVersion", 1).put("repository", SignedPackageRepository.REPOSITORY)
            .put("revision", revision).put("packages", JSONArray(listOf(record))).toString().encodeToByteArray()
        requests[SignedPackageRepository.CATALOG_URL] = JSONObject().put("keyId", keyId)
            .put("payload", Base64.getEncoder().encodeToString(payload))
            .put("signature", signer.sign(SignedPackageRepository.DOMAIN.encodeToByteArray() + payload))
            .toString().encodeToByteArray()
        requests[url] = archive
    }

    private fun KeyPair.hex() = HexFormat.of().formatHex(public.encoded.takeLast(32).toByteArray())
    private fun KeyPair.sign(bytes: ByteArray) = Signature.getInstance("Ed25519").run {
        initSign(private); update(bytes); HexFormat.of().formatHex(sign())
    }
}
