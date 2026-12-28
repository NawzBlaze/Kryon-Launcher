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

    private val curatedFeatured: List<OnlineSkinItem> = listOf(
        OnlineSkinItem("Dream", "Dream", "Creator"),
        OnlineSkinItem("Technoblade", "Technoblade", "Legend"),
        OnlineSkinItem("MHF_Steve", "Classic Steve", "Classic"),
        OnlineSkinItem("MHF_Alex", "Classic Alex", "Classic", SkinModel.SLIM),
        OnlineSkinItem("MHF_Herobrine", "Herobrine", "Myth"),
        OnlineSkinItem("Notch", "Notch", "Classic"),
        OnlineSkinItem("jeb_", "jeb_", "Classic"),
        OnlineSkinItem("Dinnerbone", "Dinnerbone", "Classic"),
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
        OnlineSkinItem("MrBeast", "MrBeast", "Creator"),
        OnlineSkinItem("ClownPierce", "ClownPierce", "PvP"),
        OnlineSkinItem("Rekrap2", "Rekrap2", "Creator"),
        OnlineSkinItem("ParrotX2", "ParrotX2", "Creator"),
        OnlineSkinItem("Wemmbu", "Wemmbu", "PvP"),
        OnlineSkinItem("TapL", "TapL", "PvP"),
        OnlineSkinItem("Purpled", "Purpled", "PvP"),
        OnlineSkinItem("fruitberries", "fruitberries", "PvP"),
        OnlineSkinItem("Feinberg", "Feinberg", "Speedrun"),
        OnlineSkinItem("Couriway", "Couriway", "Speedrun"),
        OnlineSkinItem("GoodTimesWithScar", "Scar", "Builder"),
        OnlineSkinItem("BdoubleO100", "BdoubleO", "Builder"),
        OnlineSkinItem("Etho", "Etho", "Redstone"),
        OnlineSkinItem("Docm77", "Docm77", "Redstone"),
        OnlineSkinItem("Xisuma", "Xisuma", "Builder"),
        OnlineSkinItem("Tango", "TangoTek", "Redstone"),
        OnlineSkinItem("ImpulseSV", "ImpulseSV", "Redstone"),
        OnlineSkinItem("GeminiTay", "GeminiTay", "Builder", SkinModel.SLIM),
        OnlineSkinItem("PearlescentMoon", "PearlescentMoon", "Builder", SkinModel.SLIM),
        OnlineSkinItem("SmallishBeans", "SmallishBeans", "Builder"),
        OnlineSkinItem("LDShadowLady", "LDShadowLady", "Creator", SkinModel.SLIM),
        OnlineSkinItem("SB737", "SB737", "Hardcore"),
        OnlineSkinItem("Wadzee", "Wadzee", "Hardcore"),
        OnlineSkinItem("Fundy", "Fundy", "Creator"),
        OnlineSkinItem("Tubbo", "Tubbo", "Creator"),
        OnlineSkinItem("Quackity", "Quackity", "Creator"),
        OnlineSkinItem("KarlJacobs", "KarlJacobs", "Creator"),
        OnlineSkinItem("Punz", "Punz", "PvP"),
        OnlineSkinItem("Antfrost", "Antfrost", "PvP"),
        OnlineSkinItem("Awesamdude", "Awesamdude", "Redstone"),
        OnlineSkinItem("Hannahxxrose", "Hannahxxrose", "PvP", SkinModel.SLIM),
        OnlineSkinItem("Wallibear", "Wallibear", "PvP"),
        OnlineSkinItem("Bombies", "Bombies", "PvP", SkinModel.SLIM),
        OnlineSkinItem("SammyGreen", "SammyGreen", "PvP"),
        OnlineSkinItem("xNestorio", "xNestorio", "PvP"),
        OnlineSkinItem("Huahwi", "Huahwi", "PvP"),
        OnlineSkinItem("SSundee", "SSundee", "Creator"),
        OnlineSkinItem("Unspeakable", "Unspeakable", "Creator"),
        OnlineSkinItem("Preston", "Preston", "Creator"),
        OnlineSkinItem("acookiegod", "acookiegod", "Hardcore"),
        OnlineSkinItem("Sandiction", "Sandiction", "Hardcore"),
        OnlineSkinItem("Kolani", "Kolani", "Hardcore"),
        OnlineSkinItem("Mogswamp", "Mogswamp", "Builder"),
        OnlineSkinItem("fWhip", "fWhip", "Builder"),
        OnlineSkinItem("MythicalSausage", "MythicalSausage", "Builder"),
        OnlineSkinItem("Pixlriffs", "Pixlriffs", "Builder"),
        OnlineSkinItem("Keralis", "Keralis", "Builder"),
        OnlineSkinItem("Cubfan135", "Cubfan135", "Redstone"),
        OnlineSkinItem("iskall85", "iskall85", "Builder"),
        OnlineSkinItem("RenDog", "RenDog", "Roleplay"),
        OnlineSkinItem("VintageBeef", "VintageBeef", "Builder"),
        OnlineSkinItem("FalseSymmetry", "FalseSymmetry", "Builder", SkinModel.SLIM),
        OnlineSkinItem("ZombieCleo", "ZombieCleo", "Builder", SkinModel.SLIM),
        OnlineSkinItem("MHF_Creeper", "Creeper", "Mobs"),
        OnlineSkinItem("MHF_Enderman", "Enderman", "Mobs"),
        OnlineSkinItem("MHF_Skeleton", "Skeleton", "Mobs"),
        OnlineSkinItem("MHF_Zombie", "Zombie", "Mobs"),
        OnlineSkinItem("MHF_Blaze", "Blaze", "Mobs"),
        OnlineSkinItem("MHF_Ghast", "Ghast", "Mobs"),
        OnlineSkinItem("MHF_Golem", "Iron Golem", "Mobs"),
        OnlineSkinItem("MHF_PigZombie", "Zombified Piglin", "Mobs"),
        OnlineSkinItem("MHF_Slime", "Slime", "Mobs"),
        OnlineSkinItem("MHF_Spider", "Spider", "Mobs"),
        OnlineSkinItem("MHF_Villager", "Villager", "Mobs"),
        OnlineSkinItem("MHF_Wither", "Wither", "Mobs")
    )

    /**
     * The names this gallery can honestly promise.
     *
     * Every entry is a real Minecraft account whose skin exists on record (the curated
     * creators and Mojang's `MHF_*` "Mob Head Fixer" accounts, which is what produces
     * the mob-head skins). Earlier this list also carried ~200 synthesized usernames
     * ("CrimsonKnight", "Viper", "AzureWolf") and a few hundred generic words; the tile
     * previews are fetched from mc-heads, which answers *every* name with the default
     * Steve skin — so the gallery was mostly a wall of identical Steves labelled
     * "1,000+ skins", and "Setup" announced a success while showing Steve.
     *
     * A name is not a skin. Anything the player actually wants (their own account, a
     * creator, a friend) goes through the search field, which asks for that exact name.
     */
    val featuredSkins: List<OnlineSkinItem> by lazy {
        val seen = HashSet<String>(curatedFeatured.size)
        curatedFeatured.filter { seen.add(it.username.lowercase()) }
    }

    /** "All" first, then the categories that actually have entries, in curated order. */
    val categories: List<String> by lazy {
        listOf("All") + featuredSkins.map { it.category }.distinct()
    }
}
