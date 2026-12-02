package com.kryon.launcher.core.skins

import com.kryon.launcher.core.model.SkinModel

data class OnlineSkinItem(
    val username: String,
    val displayName: String,
    val category: String,
    val model: SkinModel = SkinModel.CLASSIC
) {
    val previewBodyUrl: String
        get() = "https://mc-heads.net/body/$username/120"

    val rawSkinUrl: String
        get() = "https://mc-heads.net/skin/$username"
}

object OnlineSkinCatalog {
    val featuredSkins: List<OnlineSkinItem> = listOf(
        OnlineSkinItem("Dream", "Dream", "Creator"),
        OnlineSkinItem("Technoblade", "Technoblade", "Legend"),
        OnlineSkinItem("MHF_Steve", "Classic Steve", "Classic"),
        OnlineSkinItem("MHF_Alex", "Classic Alex", "Classic", SkinModel.SLIM),
        OnlineSkinItem("MHF_Herobrine", "Herobrine", "Myth"),
        OnlineSkinItem("Notch", "Notch", "Classic"),
        OnlineSkinItem("Grian", "Grian", "Builder"),
        OnlineSkinItem("MumboJumbo", "Mumbo", "Redstone"),
        OnlineSkinItem("DanTDM", "DanTDM", "Creator"),
        OnlineSkinItem("TommyInnit", "TommyInnit", "Creator"),
        OnlineSkinItem("Philza", "Philza", "Hardcore"),
        OnlineSkinItem("WilburSoot", "WilburSoot", "Creator"),
        OnlineSkinItem("Ranboo", "Ranboo", "Creator"),
        OnlineSkinItem("GeorgeNotFound", "GeorgeNotFound", "Creator"),
        OnlineSkinItem("Sapnap", "Sapnap", "PvP"),
        OnlineSkinItem("BadBoyHalo", "BadBoyHalo", "Creator"),
        OnlineSkinItem("Skeppy", "Skeppy", "PvP"),
        OnlineSkinItem("CaptainSparklez", "CaptainSparklez", "Classic"),
        OnlineSkinItem("Illumina", "Illumina", "Speedrun"),
        OnlineSkinItem("PrestonPlayz", "PrestonPlayz", "Creator"),
        OnlineSkinItem("Aphmau", "Aphmau", "Roleplay", SkinModel.SLIM),
        OnlineSkinItem("Stampy", "Stampy", "Classic"),
        OnlineSkinItem("PewDiePie", "PewDiePie", "Creator"),
        OnlineSkinItem("MrBeast", "MrBeast", "Creator")
    )
}
