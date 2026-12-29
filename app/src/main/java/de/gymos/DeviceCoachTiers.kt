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

    // Metadata verified against the immutable artifact pointer only; not a download option.
    val multilingualCompactCandidate = LocalModelCandidate(
        DeviceCoachTier.LITE, "Qwen3-0.6B INT4 (no-think)", 347_251_840L,
        "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139",
        "6aa2daf8aba4aa456797fb8040b36a3948bcfda7",
        "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/6aa2daf8aba4aa456797fb8040b36a3948bcfda7/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
        "qwen3-0.6b-int4-compact.litertlm", "Apache-2.0",
    )
    // Runtime 0.13.1 compatibility, German quality, actual ARM RAM measurement and
    // compact context (maximum 1280) still require verification. Never activate here.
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
