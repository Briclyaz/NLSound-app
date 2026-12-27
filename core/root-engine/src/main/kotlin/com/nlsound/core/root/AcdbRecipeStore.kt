package com.nlsound.core.root

import com.nlsound.core.audio.acdb.recipe.AcdbPatchRecipe

data class SavedAcdbRecipeEntry(
    val slug: String,
    val filePath: String,
    val recipe: AcdbPatchRecipe,
)

/**
 * Lightweight JSON persistence & public import/export manager for [AcdbPatchRecipe] (`~0.5–3 KB`
 * declarative JSON files — never bundling multi-megabyte `.acdb` calibration binaries).
 */
class AcdbRecipeStore {

    fun sanitizeSlug(raw: String): String {
        val cleaned = raw.trim()
            .removeSuffix(".json")
            .lowercase()
            .replace(Regex("""[^a-z0-9._-]+"""), "_")
            .trim('_', '.', '-')
        return cleaned.ifBlank { "acdb_recipe" }.take(64)
    }

    suspend fun saveNamedRecipe(
        backend: RootBackend,
        slugOrName: String,
        recipe: AcdbPatchRecipe,
    ): Boolean {
        val slug = sanitizeSlug(slugOrName.ifBlank { recipe.name })
        if (!backend.mkdirs(RootPaths.ACDB_RECIPES_DIR)) return false
        val targetPath = "${RootPaths.ACDB_RECIPES_DIR}/$slug.json"
        return backend.writeText(targetPath, recipe.toPrettyJson(), "0600")
    }

    suspend fun loadNamedRecipe(
        backend: RootBackend,
        slug: String,
    ): Result<AcdbPatchRecipe> = runCatching {
        val clean = sanitizeSlug(slug)
        val path = "${RootPaths.ACDB_RECIPES_DIR}/$clean.json"
        val raw = backend.readText(path)
            ?: throw IllegalStateException("Saved ACDB recipe not found: $path")
        AcdbPatchRecipe.fromJson(raw)
    }

    suspend fun listSavedRecipes(backend: RootBackend): List<SavedAcdbRecipeEntry> {
        if (!backend.isDirectory(RootPaths.ACDB_RECIPES_DIR)) return emptyList()
        return backend.listDir(RootPaths.ACDB_RECIPES_DIR)
            .filter { it.endsWith(".json", ignoreCase = true) }
            .sorted()
            .mapNotNull { fileName ->
                val fullPath = "${RootPaths.ACDB_RECIPES_DIR}/$fileName"
                val text = backend.readText(fullPath) ?: return@mapNotNull null
                val parsed = runCatching { AcdbPatchRecipe.fromJson(text) }.getOrNull() ?: return@mapNotNull null
                SavedAcdbRecipeEntry(
                    slug = fileName.removeSuffix(".json"),
                    filePath = fullPath,
                    recipe = parsed,
                )
            }
    }

    suspend fun deleteNamedRecipe(
        backend: RootBackend,
        slug: String,
    ): Boolean {
        val clean = sanitizeSlug(slug)
        return backend.deleteRecursive("${RootPaths.ACDB_RECIPES_DIR}/$clean.json")
    }

    suspend fun exportRecipeToPublicStorage(
        backend: RootBackend,
        recipe: AcdbPatchRecipe,
        preferredFileName: String = "",
    ): Result<String> = runCatching {
        val root = resolveWritablePublicDir(backend)
            ?: throw IllegalStateException("Public storage directory unavailable for ACDB recipe export")
        val baseSlug = sanitizeSlug(preferredFileName.ifBlank { recipe.name.ifBlank { "nlsound_acdb_recipe" } })
        val dstPath = "$root/$baseSlug.json"
        val payload = recipe.toPrettyJson()
        check(backend.writeText(dstPath, payload, "0644")) {
            "Failed to write ACDB recipe JSON to $dstPath"
        }
        val readBack = backend.readText(dstPath)
            ?: throw IllegalStateException("Failed to verify exported ACDB recipe at $dstPath")
        val verified = AcdbPatchRecipe.fromJson(readBack)
        check(verified == recipe) { "Round-trip verification mismatch for exported ACDB recipe at $dstPath" }
        dstPath
    }

    suspend fun importRecipeFromFile(
        backend: RootBackend,
        filePath: String,
    ): Result<AcdbPatchRecipe> = runCatching {
        val raw = backend.readText(filePath.trim())
            ?: throw IllegalStateException("Cannot read ACDB recipe file: $filePath")
        AcdbPatchRecipe.fromJson(raw)
    }

    suspend fun resolveCandidatePublicDirs(backend: RootBackend): List<String> = buildList {
        val discovered = PublicStoragePaths.discoverEmulatedStorageRoot(backend)
        if (discovered != null) {
            add(PublicStoragePaths.underRoot(discovered, PUBLIC_RECIPES_RELATIVE_PATH))
        }
        if (PublicStoragePaths.isEmulatedStorageMounted(backend)) {
            add(RootPaths.PUBLIC_ACDB_RECIPES_PRIMARY_DIR)
        }
        add(RootPaths.PUBLIC_ACDB_RECIPES_FALLBACK_DIR)
    }.distinct()

    private suspend fun resolveWritablePublicDir(backend: RootBackend): String? {
        for (candidate in resolveCandidatePublicDirs(backend)) {
            if (backend.mkdirs(candidate)) return candidate
        }
        return null
    }

    companion object {
        private const val PUBLIC_RECIPES_RELATIVE_PATH = "NLSound/acdb_recipes"
    }
}
