package com.launchers_plugin.renderer.buildscript

import com.launchers_plugin.renderer.buildscript.RendererConfig.Env
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipFile

/** One renderer of the pack. [id] is unique inside the APK and keeps the user's selection stable. */
data class PackedRenderer(val id: String, val config: RendererConfig, val isDefault: Boolean)

/** All renderers found in a renderers folder, the default one first. */
class RendererPack(val renderers: List<PackedRenderer>) {
    private val json = Json { encodeDefaults = true }

    /** The renderer shown by launchers that only understand one renderer per APK. */
    val default: RendererConfig get() = renderers.first().config

    /** Value of the `fclPlugin_V3` string resource. */
    fun v3ResValue(): String = escape(JsonArray(renderers.map {
        JsonObject(mapOf("id" to JsonPrimitive(it.id)) + json.encodeToJsonElement(it.config).jsonObject)
    }).toString())

    /** Value of the `fclPlugin_V2` string resource (default renderer only). */
    fun v2ResValue(): String = escape(json.encodeToString(RendererConfig.serializer(), default))

    /** Manifest placeholders of the old V1 format (default renderer only). */
    fun legacyPlaceholders(): Map<String, String> = legacyManifest {
        displayName = default.displayName
        rendererName = default.rendererId
        rendererLib = default.rendererGLPath.removePrefix("**|")
        eglLib = default.rendererEGLPath.let {
            if (it.startsWith("**|")) "/" + it.removePrefix("**|") else it
        }
        minMCVer = default.minMCVer.orEmpty()
        maxMCVer = default.maxMCVer.orEmpty()
        val env = mutableMapOf("POJAV_RENDERER" to default.rendererId)
        default.env.forEach {
            when (it) {
                is Env.NormalEnv -> env[it.key] = it.value
                is Env.SelectableEnv -> if (it.check != false) env[it.key] = it.items.defaultValue
                is Env.CustomizableEnv -> it.defaultValue?.let { value -> env[it.key] = value }
                is Env.ToggleableEnv -> if (it.toggle) env[it.key] = it.value
            }
        }
        if (default.dlopenLibPaths.isNotEmpty()) {
            env["DLOPEN"] = default.dlopenLibPaths.joinToString(",") { it.removePrefix("**|") }
        }
        boatEnv { putAll(env) }
        pojavEnv { putAll(env) }
    }

    private fun escape(value: String) =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("'", "\\'")
}

private class Preset(
    val name: String,
    val egl: String,
    val env: List<Env>,
)

/** Renderers that work without a JSON file, keyed by their main library. */
private val presets: Map<String, Preset> = mapOf(
    "libMobileGL.so" to Preset(
        "MobileGL", "**|libMobileGL.so", buildEnvs {
            normal("LIBGL_ES", "3")
            selectable(
                key = "MOBILEGL_BACKEND_TYPE",
                title = RendererConfig.MetaString("title_backend_type"),
                items = RendererConfig.EnvItems("DirectGLES", listOf("DirectVulkan")),
            )
        }
    ),
    "libmobileglues.so" to Preset(
        "MobileGlues", "**|libmobileglues.so", buildEnvs { normal("LIBGL_ES", "3") }
    ),
    "libng_gl4es.so" to Preset(
        "Krypton Wrapper", "libEGL.so", buildEnvs {
            normal("LIBGL_ES", "3")
            normal("LIBGL_GL", "31")
            normal("LIBGL_USE_MC_COLOR", "1")
            normal("LIBGL_NORMALIZE", "1")
            normal("LIBGL_NOERROR", "1")
        }
    ),
)

/** Zip entry folder that holds the native libraries, per archive type. */
private fun libPrefix(archive: File) = if (archive.extension == "aar") "jni/" else "lib/"

private fun libEntries(archive: File): List<Pair<String, Long>> = ZipFile(archive).use { zip ->
    zip.entries().asSequence()
        .filter { it.name.startsWith(libPrefix(archive)) && it.name.endsWith(".so") }
        .map { it.name.removePrefix(libPrefix(archive)) to it.crc }
        .toList()
}

/**
 * Reads a renderers folder. Every `.aar` or `.apk` is one renderer, optionally described by a
 * `.json` file with the same name. A `.json` file alone describes a renderer whose libraries
 * are in `app/src/main/jniLibs`. Native libraries (and AAR assets) are unpacked into [output].
 */
fun loadRendererPack(folder: File, output: File): RendererPack {
    val files = folder.listFiles()?.filter { it.isFile }.orEmpty()
    val archives = files.filter { it.extension == "aar" || it.extension == "apk" }
    val jsons = files.filter { it.extension == "json" }
    val names = (archives + jsons).map { it.nameWithoutExtension }.distinct().sorted()
    require(names.isNotEmpty()) {
        "No renderers found. Put an .aar, .apk or .json file into ${folder.absolutePath}"
    }

    output.deleteRecursively()
    val libOwners = mutableMapOf<String, Pair<String, Long>>()
    val renderers = names.map { fileName ->
        val own = archives.filter { it.nameWithoutExtension == fileName }
        require(own.size <= 1) { "Both $fileName.aar and $fileName.apk exist, keep one" }
        val archive = own.firstOrNull()
        val override = jsons.firstOrNull { it.nameWithoutExtension == fileName }
            ?.let { Json.parseToJsonElement(it.readText()).jsonObject }
            ?: JsonObject(emptyMap())

        val libs = archive?.let(::libEntries).orEmpty()
        archive?.let { require(libs.isNotEmpty()) { "${it.name} contains no native libraries" } }
        // All renderers share one native library folder inside the APK
        libs.forEach { (path, crc) ->
            val previous = libOwners.put(path, fileName to crc)
            require(previous == null || previous.second == crc || path.endsWith("/libc++_shared.so")) {
                "$fileName and ${previous?.first} both ship a different $path, they cannot share an APK"
            }
        }
        archive?.let { unpack(it, output) }

        fun text(key: String) = override[key]?.jsonPrimitive?.contentOrNull

        val libNames = libs.map { it.first.substringAfterLast('/') }.distinct()
        val main = text("rendererGLPath")?.removePrefix("**|")
            ?: libNames.firstOrNull { it in presets }
            ?: libNames.filter { it != "libc++_shared.so" }.singleOrNull()
        requireNotNull(main) {
            "Cannot tell which library of $fileName is the renderer. " +
                "Add $fileName.json with \"rendererGLPath\". Libraries: $libNames"
        }
        val preset = presets[main]

        val config = RendererConfig(
            displayName = text("displayName") ?: preset?.name ?: fileName,
            rendererId = text("rendererId") ?: "opengles3",
            rendererGLPath = text("rendererGLPath") ?: nativePath(main),
            rendererEGLPath = text("rendererEGLPath") ?: preset?.egl ?: nativePath(main),
            dlopenLibPaths = override["dlopenLibPaths"]?.jsonArray
                ?.map { it.jsonPrimitive.content }.orEmpty(),
            env = override["env"]?.jsonArray?.map { Json.decodeFromJsonElement<Env>(it) }
                ?: preset?.env.orEmpty(),
            minMCVer = text("minMCVer"),
            maxMCVer = text("maxMCVer"),
        )
        val id = fileName.lowercase().replace(Regex("[^a-z0-9._-]+"), "_")
        PackedRenderer(id, config, override["default"]?.jsonPrimitive?.booleanOrNull == true)
    }

    require(renderers.map { it.id }.distinct().size == renderers.size) {
        "Two renderer file names only differ by case or symbols"
    }
    require(renderers.map { it.config.displayName }.distinct().size == renderers.size) {
        "Two renderers have the same displayName, set a different one in their .json"
    }
    return RendererPack(renderers.sortedByDescending { it.isDefault })
}

private fun unpack(archive: File, output: File) = ZipFile(archive).use { zip ->
    val prefix = libPrefix(archive)
    val root = output.canonicalFile
    zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
        val path = when {
            entry.name.startsWith(prefix) && entry.name.endsWith(".so") ->
                "jniLibs/" + entry.name.removePrefix(prefix)
            archive.extension == "aar" && entry.name.startsWith("assets/") -> entry.name
            else -> return@forEach
        }
        val target = File(root, path).canonicalFile
        require(target.startsWith(root)) { "Unsafe entry ${entry.name} in ${archive.name}" }
        target.parentFile.mkdirs()
        zip.getInputStream(entry).use { input -> target.outputStream().use { input.copyTo(it) } }
    }
}
