package com.android.purebilibili.feature.settings

internal fun selectPreferredAppUpdateAsset(
    assets: List<AppUpdateAsset>
): AppUpdateAsset? {
    return assets
        .asSequence()
        .filter { it.isApk }
        .sortedWith(
            compareBy<AppUpdateAsset> { asset ->
                val lowercaseName = asset.name.lowercase()
                when {
                    "arm64" in lowercaseName -> 1
                    "x86" in lowercaseName -> 1
                    "universal" in lowercaseName -> 0
                    else -> 0
                }
            }.thenByDescending { it.sizeBytes }
        )
        .firstOrNull()
}

/**
 * 选择 BDS 差量补丁（若该版本提供）。
 * 补丁必须自带 SHA-256 digest（asset digest 或 build-metadata 中的同名条目），
 * 否则合成后无法校验，直接放弃补丁走全量。
 */
internal fun selectPreferredAppUpdatePatch(
    assets: List<AppUpdateAsset>,
    buildMetadata: AppReleaseBuildMetadata?
): AppUpdateAsset? {
    return assets
        .asSequence()
        .filter { it.isBds }
        .firstOrNull { patch ->
            val digest = patch.sha256Digest
                ?: buildMetadata?.artifacts
                    ?.firstOrNull { it.name.equals(patch.name, ignoreCase = true) }
                    ?.sha256
                    ?.trim()
            !digest.isNullOrBlank()
        }
}

/** Prefer the checksum published with the asset, then fall back to release build metadata. */
internal fun resolveAppUpdateExpectedSha256(
    asset: AppUpdateAsset,
    buildMetadata: AppReleaseBuildMetadata?
): String? {
    return asset.sha256Digest ?: buildMetadata
        ?.artifacts
        ?.firstOrNull { it.name.equals(asset.name, ignoreCase = true) }
        ?.sha256
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}
