package de.gymos

/** Local tiers only; cloud has its own opt-in and is never selected by these policies. */
internal enum class DeviceCoachTier { RULES, LITE, STANDARD }

internal data class LocalModelCandidate(
    val tier: DeviceCoachTier,
    val name: String,
    val bytes: Long,
    val sha256: String,
    val revision: String,
    val pinnedUrl: String,
    val storeName: String,
    val license: String,
)

/** Metadata only. A compact download is not evidence of low peak RAM or German output quality. */
internal object DeviceCoachTiers {
    val lite = LocalModelCandidate(
        DeviceCoachTier.LITE, "SmolLM2-135M-Instruct", 142_819_328L,
        "ccdc5c85735743f081b7d44ca309cab569f76c0f2f0e8e163449a63721969c37",
        "749fc23bc8d7ef89db031d075004289c88f41c2f",
        "https://huggingface.co/litert-community/SmolLM2-135M-Instruct/resolve/749fc23bc8d7ef89db031d075004289c88f41c2f/SmolLM2_135M_Instruct.litertlm",
        "smollm2-135m-instruct.litertlm",
        "Apache-2.0",
    )
    val standard = LocalModelCandidate(
        DeviceCoachTier.STANDARD, "Qwen3-0.6B", DeviceCoachArtifact.BYTES,
        DeviceCoachArtifact.SHA256, "3adacb36657dbe0119addf143782ed973c680716",
        DeviceCoachArtifact.URL, DeviceCoachArtifact.STORE_NAME, "Apache-2.0",
    )

    // Also under review: Qwen3-0.6B-int4 no-think, ~347 MB, multilingual.
    // Only the moving HEAD file pointer has been verified; do not download or offer
    // this candidate until exact pinned artifact, native runtime and weak-device tests pass.
    // Deliberately locked in source, not a mutable preference or server flag.
    // Revisit only after verified matching runtime architecture, model config/tokenizer,
    // target locale and physical ARM stability/memory acceptance.
    const val LITE_RELEASED = false
    val liteBlockReason = "Experimentell · 143 MB · Deutsche Qualität und Gerätekompatibilität noch nicht bestätigt. Kein Download verfügbar."

    fun support(tier: DeviceCoachTier, runtime: Boolean, isArm64: Boolean, lowRamDevice: Boolean, totalRam: Long): Boolean =
        when (tier) {
            DeviceCoachTier.RULES -> true
            DeviceCoachTier.LITE -> false // never use unmeasured thresholds or silently select it
            DeviceCoachTier.STANDARD -> runtime && isArm64 && !lowRamDevice &&
                totalRam >= DeviceCoachArtifact.MIN_TOTAL_RAM
        }

    /** Explicit selection is necessary but not sufficient; never fall forward to a different model. */
    fun canGenerate(
        tier: DeviceCoachTier,
        explicitlySelected: Boolean,
        supported: Boolean,
        verifiedInstalled: Boolean,
        lowMemory: Boolean,
        availableRam: Long,
        thermalSevere: Boolean,
    ): Boolean =
        tier == DeviceCoachTier.STANDARD && explicitlySelected && supported && verifiedInstalled &&
            !lowMemory && !thermalSevere && availableRam >= DeviceCoachArtifact.MIN_AVAILABLE_RAM

    fun canOfferDownload(tier: DeviceCoachTier, supported: Boolean): Boolean =
        tier == DeviceCoachTier.STANDARD && supported

    fun activeTier(explicitlyStandard: Boolean, supported: Boolean, verifiedInstalled: Boolean): DeviceCoachTier =
        if (explicitlyStandard && supported && verifiedInstalled) DeviceCoachTier.STANDARD else DeviceCoachTier.RULES
}
