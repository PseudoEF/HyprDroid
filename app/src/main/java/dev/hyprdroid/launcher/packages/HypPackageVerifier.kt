package dev.hyprdroid.launcher.packages

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.math.ec.rfc8032.Ed25519

internal class HypPackageVerifier(pinnedKeys: Map<String, String>) {
    private val keys = pinnedKeys.mapValues { (_, key) -> Ed25519PublicKeyParameters(key.decodeHex(32), 0) }

    private fun authenticate(entry: CatalogPackage, artifact: InputStream): ByteArray {
        val key = keys[entry.keyId] ?: throw PackageException(tr(R.string.msg_the_package_publisher_is_not_in_the_trus))
        val expectedDigest = entry.sha256.decodeHex(32)
        val signature = entry.signature.decodeHex(64)
        val bytes = readPackageBytes(artifact, MAX_ARCHIVE_BYTES)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        if (!MessageDigest.isEqual(digest, expectedDigest)) throw PackageException(tr(R.string.msg_package_sha_256_does_not_match))
        if (!key.verify(Ed25519.Algorithm.Ed25519, null, bytes, 0, bytes.size, signature, 0)) {
            throw PackageException(tr(R.string.msg_package_ed25519_signature_is_invalid))
        }
        return bytes
    }

    fun prepare(entry: CatalogPackage, artifact: InputStream, stage: File, retainArchive: Boolean = false): PackageManifest {
        val bytes = authenticate(entry, artifact)
        val archive = stage.resolve("archive.hyp")
        archive.outputStream().use { it.write(bytes); if (retainArchive) it.fd.sync() }
        val content = stage.resolve("content")
        checkDirectoryCreated(content)
        ZipFile(archive).use { unpack(it, content) }
        val manifestFile = content.resolve("manifest.json")
        if (!manifestFile.isFile) throw PackageException(tr(R.string.msg_the_archive_has_no_manifest_json))
        val manifest = packageMetadata(tr(R.string.msg_the_package_manifest_is_corrupted)) {
            val manifestBytes = manifestFile.inputStream().use { readPackageBytes(it, MAX_MANIFEST_BYTES) }
            PackageManifest.decode(parsePackageJson(manifestBytes))
        }
        if (manifest != entry.manifest) throw PackageException(tr(R.string.msg_the_manifest_differs_from_the_catalog_en))
        if (!content.resolve(manifest.entry).isFile) throw PackageException(tr(R.string.msg_entry_point_missing))
        if (!retainArchive && !archive.delete()) throw PackageException(tr(R.string.msg_could_not_finish_preparing_the_package))
        return manifest
    }

    /** Derives the entrypoint from the exact authenticated archive, never from a stored hash. */
    fun verifiedEntrypoint(entry: CatalogPackage, archive: InputStream): ByteArray {
        val bytes = authenticate(entry, archive)
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val file = zip.nextEntry ?: break
                // Executable v1 packages have one entrypoint and the root manifest.
                if (file.name == entry.manifest.entry && !file.isDirectory) {
                    return readPackageBytes(zip, MAX_MANIFEST_BYTES)
                }
                if (file.name != "manifest.json") throw PackageException(tr(R.string.msg_unsupported_lua_package_content))
                readPackageBytes(zip, MAX_MANIFEST_BYTES)
            }
        }
        throw PackageException(tr(R.string.msg_no_verified_entry_point))
    }

    private fun unpack(archive: ZipFile, content: File) {
        if (archive.size() !in 1..MAX_ENTRIES) throw PackageException(tr(R.string.msg_invalid_number_of_archive_entries))
        val paths = mutableSetOf<String>()
        var totalBytes = 0L
        for (member in archive.entries()) {
            val path = member.name.removeSuffix("/")
            validateArchivePath(path)
            if (!paths.add(path.lowercase(Locale.ROOT))) throw PackageException(tr(R.string.msg_duplicate_path_in_archive))

            val size = member.size
            val maximum = if (path == "manifest.json") MAX_MANIFEST_BYTES else MAX_FILE_BYTES
            if (size !in 0L..maximum.toLong() || totalBytes + size > MAX_EXPANDED_BYTES ||
                member.compressedSize !in 0L..MAX_ARCHIVE_BYTES.toLong() || size > member.compressedSize * 100 + 64 * 1024
            ) {
                throw PackageException(tr(R.string.msg_archive_limits_exceeded))
            }
            val destination = content.resolve(path)
            if (member.isDirectory) {
                if (size != 0L) throw PackageException(tr(R.string.msg_invalid_directory_entry_in_archive))
                checkDirectoryCreated(destination)
                continue
            }

            checkDirectoryCreated(checkNotNull(destination.parentFile))
            if (!destination.createNewFile()) throw PackageException(tr(R.string.msg_path_conflict_in_archive))
            var written = 0L
            val crc = CRC32()
            archive.getInputStream(member).use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        written += count
                        if (written > size || totalBytes + written > MAX_EXPANDED_BYTES) {
                            throw PackageException(tr(R.string.msg_declared_file_size_exceeded))
                        }
                        crc.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            if (written != size || crc.value != member.crc) throw PackageException(tr(R.string.msg_zip_entry_integrity_violated))
            totalBytes += written
        }
    }

    companion object {
        private const val MAX_ARCHIVE_BYTES = 8 * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 24 * 1024 * 1024
        private const val MAX_FILE_BYTES = 8 * 1024 * 1024
        private const val MAX_MANIFEST_BYTES = 16 * 1024
        private const val MAX_ENTRIES = 256
    }
}

internal fun checkDirectoryCreated(directory: File) {
    if (!directory.isDirectory && !directory.mkdirs()) throw PackageException(tr(R.string.msg_could_not_create_the_package_directory))
}

internal fun String.decodeHex(size: Int): ByteArray {
    if (length != size * 2 || any { it !in '0'..'9' && it !in 'a'..'f' }) {
        throw PackageException(tr(R.string.msg_invalid_checksum_signature_or_public_key))
    }
    return ByteArray(size) { index -> substring(index * 2, index * 2 + 2).toInt(16).toByte() }
}
