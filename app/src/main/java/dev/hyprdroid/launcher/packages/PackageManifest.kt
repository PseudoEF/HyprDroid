package dev.hyprdroid.launcher.packages

import dev.hyprdroid.launcher.ui.tr

import dev.hyprdroid.launcher.R

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class PackageException(message: String, cause: Throwable? = null) : IOException(message, cause)

@ConsistentCopyVisibility
internal data class PackageVersion private constructor(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<PackageVersion> {
    override fun compareTo(other: PackageVersion): Int =
        compareValuesBy(this, other, PackageVersion::major, PackageVersion::minor, PackageVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val format = Regex("(0|[1-9][0-9]{0,9})\\.(0|[1-9][0-9]{0,9})\\.(0|[1-9][0-9]{0,9})")

        fun parse(text: String): PackageVersion {
            val parts = format.matchEntire(text)?.groupValues?.drop(1)?.map { it.toIntOrNull() }
            val (major, minor, patch) = parts ?: throw PackageException(tr(R.string.msg_invalid_package_version))
            if (major == null || minor == null || patch == null) {
                throw PackageException(tr(R.string.msg_invalid_package_version))
            }
            return PackageVersion(major, minor, patch)
        }
    }
}

internal data class PackageManifest(
    val id: String,
    val version: PackageVersion,
    val apiVersion: Int,
    val runtime: String,
    val entry: String,
    val permissions: Set<String>,
    val dependencies: Map<String, PackageVersion>,
) {
    fun encode() = JSONObject()
        .put("id", id)
        .put("version", version.toString())
        .put("apiVersion", apiVersion)
        .put("runtime", runtime)
        .put("entry", entry)
        .put("permissions", JSONArray(permissions.sorted()))
        .put("dependencies", JSONObject(dependencies.mapValues { it.value.toString() }))

    companion object {
        private val fields = setOf("id", "version", "apiVersion", "runtime", "entry", "permissions", "dependencies")
        private val permissionsV1 = setOf("terminal.print", "system.device", "system.battery", "ui.window", "ui.tile")

        private val permissionsV2 = setOf("ui.tile", "state.local", "system.battery", "system.time", "system.device", "system.weather", "system.media")

        fun decode(json: JSONObject): PackageManifest {
            if (json.keys().asSequence().toSet() != fields) throw PackageException(tr(R.string.msg_invalid_manifest_fields))
            val id = validatePackageId(json.requiredString("id"))
            val version = PackageVersion.parse(json.requiredString("version"))
            val api = json.get("apiVersion") as? Int
            val allowedPermissions = when (api) {
                1 -> permissionsV1
                2 -> permissionsV2
                else -> throw PackageException(tr(R.string.msg_unsupported_plugin_api_version))
            }
            val runtime = json.requiredString("runtime")
            if (runtime != "lua") throw PackageException(tr(R.string.msg_unsupported_runtime))
            val entry = json.requiredString("entry")
            validateArchivePath(entry)
            if (!entry.endsWith(".lua")) throw PackageException(tr(R.string.msg_the_entry_point_must_be_a_lua_file))

            val permissions = json.getJSONArray("permissions")
            if (permissions.length() > allowedPermissions.size) throw PackageException(tr(R.string.msg_too_many_permissions))
            val grants = (0 until permissions.length()).map { permissions.get(it) as? String }.toSet()
            if (grants.size != permissions.length() || grants.any { it !in allowedPermissions }) {
                throw PackageException(tr(R.string.msg_unknown_or_duplicate_permissions))
            }

            if (api == 2 && "ui.tile" !in grants) throw PackageException(tr(R.string.msg_plugin_api_v2_requires_ui_tile))

            val dependencies = json.getJSONObject("dependencies")
            if (dependencies.length() > 16) throw PackageException(tr(R.string.msg_too_many_dependencies))
            val requirements = dependencies.keys().asSequence().associateWith { dependency ->
                validatePackageId(dependency)
                if (dependency == id) throw PackageException(tr(R.string.msg_the_package_depends_on_itself))
                PackageVersion.parse(dependencies.requiredString(dependency))
            }
            return PackageManifest(id, version, api, runtime, entry, grants.filterNotNull().toSet(), requirements)
        }
    }
}

private val packageIdFormat = Regex("[a-z][a-z0-9]*(?:[.-][a-z0-9]+)*")
private val archiveSegmentFormat = Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,79}")

internal fun validatePackageId(id: String): String {
    if (id.length > 80 || !packageIdFormat.matches(id)) throw PackageException(tr(R.string.msg_invalid_package_id))
    return id
}

internal fun validateArchivePath(path: String) {
    val segments = path.split('/')
    if (path.length > 240 || segments.size > 16 || segments.any { !archiveSegmentFormat.matches(it) }) {
        throw PackageException(tr(R.string.msg_invalid_path_in_archive))
    }
}

internal fun JSONObject.requiredString(key: String): String =
    get(key) as? String ?: throw PackageException(tr(R.string.msg_string_expected, key))

internal fun parsePackageJson(bytes: ByteArray): JSONObject {
    val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    // Android and the JVM ship different org.json parsers. Tokenize strictly on both platforms.
    return JsonReader(text.reader()).use { reader ->
        reader.strictness = Strictness.STRICT
        val json = reader.readPackageValue() as? JSONObject
        if (json == null || reader.peek() != JsonToken.END_DOCUMENT) throw PackageException(tr(R.string.msg_json_object_expected))
        json
    }
}

private fun JsonReader.readPackageValue(depth: Int = 0): Any {
    if (depth > 8) throw PackageException(tr(R.string.msg_package_metadata_nested_too_deeply))
    return when (peek()) {
        JsonToken.BEGIN_OBJECT -> {
            val json = JSONObject()
            beginObject()
            while (hasNext()) {
                val name = nextName()
                if (json.has(name)) throw PackageException(tr(R.string.msg_duplicate_metadata_field, name))
                json.put(name, readPackageValue(depth + 1))
            }
            endObject()
            json
        }
        JsonToken.BEGIN_ARRAY -> {
            val json = JSONArray()
            beginArray()
            while (hasNext()) json.put(readPackageValue(depth + 1))
            endArray()
            json
        }
        JsonToken.STRING -> nextString()
        JsonToken.NUMBER -> nextString().toIntOrNull() ?: throw PackageException(tr(R.string.msg_integer_expected))
        else -> throw PackageException(tr(R.string.msg_invalid_metadata_field_type))
    }
}

internal inline fun <T> packageMetadata(error: String, read: () -> T): T =
    try {
        read()
    } catch (failure: PackageException) {
        throw failure
    } catch (failure: IOException) {
        throw PackageException(error, failure)
    } catch (failure: JSONException) {
        throw PackageException(error, failure)
    }
