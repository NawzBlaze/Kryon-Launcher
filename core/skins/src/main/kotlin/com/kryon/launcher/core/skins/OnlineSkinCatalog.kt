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

    private val categoryPools: Map<String, List<String>> = mapOf(
        "PvP" to listOf(
            "Shadow", "Viper", "Reaper", "Phantom", "Specter", "Wraith", "Blade", "Striker",
            "Sniper", "Assassin", "Rogue", "Hunter", "Slayer", "Fury", "Rage", "Venom",
            "Brawler", "Fighter", "Duelist", "Gladiator", "Spartan", "Viking", "Ronin", "Shogun",
            "Ninja", "Samurai", "Kage", "Shinobi", "Kenshin", "Ryu", "Ken", "Akuma",
            "Dante", "Vergil", "Nero", "Zero", "Raiden", "Genji", "Hanzo", "Reinhardt",
            "Tracer", "Mercy", "Sombra", "Doomfist", "Valkyrie", "Templar", "Crusader", "Paladin",
            "Berserker", "Mercenary", "Outlaw", "Bandit", "Pirate", "Corsair", "Captain", "Admiral",
            "Commander", "General", "Colonel", "Major", "Sergeant", "Trooper", "Ranger", "Scout",
            "Hawkeye", "Deadeye", "Sharp", "Swift", "Flash", "Bolt", "Dash", "Rush",
            "Blitz", "Storm", "Tempest", "Cyclone", "Typhoon", "Hurricane", "Tornado", "Vortex",
            "Apex", "Clutch", "Tryhard", "Sweat", "Combo", "Critical", "Hitbox", "Reach",
            "Strafe", "Sprint", "Bridge", "Bedwars", "Skywars", "UHC", "PotPvP", "Crystal"
        ),
        "Fantasy" to listOf(
            "Knight", "Wizard", "Mage", "Sorcerer", "Warlock", "Druid", "Cleric", "Bard",
            "Monk", "Necromancer", "Alchemist", "Enchanter", "Conjurer", "Illusionist", "Summoner", "Shaman",
            "Elf", "Dwarf", "Orc", "Goblin", "Troll", "Ogre", "Giant", "Titan",
            "Dragon", "Phoenix", "Griffin", "Pegasus", "Unicorn", "Hydra", "Kraken", "Leviathan",
            "King", "Queen", "Prince", "Princess", "Duke", "Duchess", "Lord", "Lady",
            "Baron", "Count", "Emperor", "Empress", "Monarch", "Royal", "Crown", "Throne",
            "Arthur", "Merlin", "Lancelot", "Galahad", "Excalibur", "Avalon", "Camelot", "Gandalf",
            "Aragorn", "Legolas", "Gimli", "Frodo", "Bilbo", "Sauron", "Smaug", "Elrond",
            "Zeus", "Thor", "Loki", "Odin", "Freya", "Ares", "Apollo", "Hades",
            "Artemis", "Athena", "Hermes", "Poseidon", "Hera", "Kronos", "Atlas", "Prometheus",
            "Valkyrie", "Fenrir", "Jormungandr", "Anubis", "Ra", "Horus", "Osiris", "Isis",
            "Arcane", "Mystic", "Rune", "Mana", "Spell", "Wand", "Staff", "Grimoire"
        ),
        "Cyber" to listOf(
            "Cyber", "Neon", "Pixel", "Retro", "Glitch", "Matrix", "Vector", "Laser",
            "Plasma", "Turbo", "Hyper", "Ultra", "Mega", "Super", "Nano", "Micro",
            "Quantum", "Photon", "Electron", "Proton", "Neutron", "Ion", "Fusion", "Reactor",
            "Android", "Cyborg", "Robot", "Mech", "Drone", "Bot", "AI", "Synth",
            "Hacker", "Coder", "Dev", "Byte", "Bit", "Nibble", "Hex", "Binary",
            "Kernel", "Root", "Admin", "Sysop", "Daemon", "Proxy", "Firewall", "Cipher",
            "Crypto", "Token", "Hash", "Node", "Server", "Client", "Packet", "Ping",
            "Pulse", "Wave", "Signal", "Freq", "Static", "Echo", "Circuit", "Wire",
            "Chip", "Core", "CPU", "GPU", "RAM", "SSD", "BIOS", "Overclock",
            "Volt", "Watt", "Amp", "Ohm", "Tesla", "Spark", "Arc", "Surge",
            "Chrome", "Steel", "Titanium", "Carbon", "Graphite", "Silicon", "Cobalt", "Tungsten",
            "Grid", "Tron", "Holo", "Virtual", "Digital", "Techno", "Mecha", "Gundam"
        ),
        "Space" to listOf(
            "Star", "Solar", "Lunar", "Eclipse", "Comet", "Meteor", "Asteroid", "Astro",
            "Cosmos", "Galaxy", "Nebula", "Nova", "Supernova", "Quasar", "Pulsar", "BlackHole",
            "Void", "Abyss", "Orbit", "Gravity", "ZeroG", "Rocket", "Shuttle", "Voyager",
            "Apollo", "Artemis", "Orion", "Andromeda", "Sirius", "Vega", "Polaris", "Altair",
            "Rigel", "Betelgeuse", "Antares", "Aldebaran", "Mercury", "Venus", "Mars", "Jupiter",
            "Saturn", "Uranus", "Neptune", "Pluto", "Titan", "Europa", "Io", "Ganymede",
            "Phobos", "Deimos", "Luna", "Terra", "Gaia", "Sol", "Helios", "Selene",
            "Zenith", "Nadir", "Horizon", "Equinox", "Solstice", "Zodiac", "Aries", "Taurus",
            "Gemini", "Cancer", "Leo", "Virgo", "Libra", "Scorpio", "Sagittarius", "Capricorn",
            "Aquarius", "Pisces", "Cassiopeia", "Perseus", "Pegasus", "Lyra", "Cygnus", "Draco",
            "Stardust", "Moonlight", "Sunshine", "Starlight", "Twilight", "Dawn", "Dusk", "Midnight",
            "SpaceMan", "Astronaut", "Cosmonaut", "Starlord", "Galactic", "Cosmic", "Celestial", "Astral"
        ),
        "Elements" to listOf(
            "Fire", "Flame", "Blaze", "Inferno", "Ember", "Ash", "Magma", "Lava",
            "Ice", "Frost", "Snow", "Blizzard", "Glacier", "Hail", "Sleet", "Winter",
            "Water", "Aqua", "Ocean", "Sea", "River", "Stream", "Brook", "Tide",
            "Wave", "Tsunami", "Rain", "Mist", "Fog", "Cloud", "Dew", "Vapor",
            "Earth", "Stone", "Rock", "Boulder", "Pebble", "Sand", "Clay", "Mud",
            "Wind", "Gale", "Breeze", "Gust", "Zephyr", "Air", "Sky", "Aether",
            "Thunder", "Lightning", "Shock", "Static", "Storm", "Tempest", "Spark", "Flash",
            "Iron", "Gold", "Silver", "Bronze", "Copper", "Tin", "Lead", "Zinc",
            "Diamond", "Emerald", "Ruby", "Sapphire", "Amethyst", "Topaz", "Opal", "Pearl",
            "Quartz", "Obsidian", "Bedrock", "Granite", "Basalt", "Marble", "Slate", "Flint",
            "Coal", "Charcoal", "Redstone", "Lapis", "Netherite", "Prismarine", "Glowstone", "Crystal"
        ),
        "Mobs" to listOf(
            "Creeper", "Zombie", "Skeleton", "Spider", "Enderman", "Blaze", "Ghast", "Slime",
            "MagmaCube", "Witch", "Villager", "Pillager", "Vindicator", "Evoker", "Ravager", "Vex",
            "Wither", "EnderDragon", "Warden", "Allay", "Axolotl", "Bee", "Cat", "Dog",
            "Wolf", "Fox", "Bear", "PolarBear", "Panda", "Frog", "Tadpole", "Goat",
            "Horse", "Donkey", "Mule", "Llama", "Camel", "Sniffer", "Armadillo", "Breeze",
            "Bogged", "Stray", "Husk", "Drowned", "Phantom", "Shulker", "Guardian", "Elder",
            "Piglin", "Hoglin", "Zoglin", "Strider", "IronGolem", "SnowGolem", "Silverfish", "Endermite",
            "Parrot", "Bat", "Squid", "GlowSquid", "Dolphin", "Turtle", "Cod", "Salmon",
            "Pufferfish", "Rabbit", "Chicken", "Cow", "Mooshroom", "Pig", "Sheep", "Ocelot"
        ),
        "Anime" to listOf(
            "Naruto", "Sasuke", "Sakura", "Kakashi", "Itachi", "Madara", "Obito", "Minato",
            "Goku", "Vegeta", "Gohan", "Piccolo", "Trunks", "Frieza", "Luffy", "Zoro",
            "Sanji", "Nami", "Robin", "Chopper", "Shanks", "Ace", "Sabo", "Law",
            "Ichigo", "Rukia", "Aizen", "Tanjiro", "Nezuko", "Zenitsu", "Inosuke", "Giyu",
            "Rengoku", "Gojo", "Yuji", "Megumi", "Sukuna", "Eren", "Mikasa", "Levi",
            "Armin", "Deku", "Bakugo", "Todoroki", "AllMight", "Saitama", "Genos", "Kirito",
            "Asuna", "Kaneki", "Light", "Ryuk", "Edward", "Alphonse", "Mustang", "Natsu",
            "Gray", "Erza", "Lucy", "Asta", "Yuno", "Meliodas", "Ban", "Escanor",
            "Spike", "Shinji", "Rei", "Asuka", "Guts", "Griffith", "Jotaro", "Dio",
            "Giorno", "Killua", "Gon", "Hisoka", "Kurapika", "Rem", "Ram", "Emilia",
            "Subaru", "Miku", "Rin", "Len", "Luka", "Kaito", "ZeroTwo", "Hinata"
        ),
        "Classic" to listOf(
            "Steve", "Alex", "Herobrine", "Entity303", "Null", "GreenSteve", "RedSteve", "BlueSteve",
            "Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Zeta", "Eta", "Theta",
            "Iota", "Kappa", "Lambda", "Mu", "Nu", "Xi", "Omicron", "Pi",
            "Rho", "Sigma", "Tau", "Upsilon", "Phi", "Chi", "Psi", "Omega",
            "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight",
            "Nine", "Ten", "Hundred", "Thousand", "Million", "Infinity", "Prime", "Vertex",
            "Builder", "Miner", "Crafter", "Explorer", "Adventurer", "Nomad", "Wanderer", "Traveler",
            "Pioneer", "Settler", "Farmer", "Fisher", "Blacksmith", "Armorer", "Weaponsmith", "Toolsmith",
            "Librarian", "Cartographer", "Butcher", "Leatherworker", "Mason", "Fletcher", "Shepherd", "Nitwit",
            "Red", "Blue", "Green", "Yellow", "Orange", "Purple", "Pink", "Cyan",
            "Magenta", "Lime", "Teal", "Indigo", "Violet", "Crimson", "Scarlet", "Cobalt",
            "Azure", "Emerald", "Amber", "Gold", "Silver", "Bronze", "Black", "White"
        )
    )

    private val adjectives = listOf(
        "Dark", "Light", "Shadow", "Neon", "Cyber", "Frost", "Fire", "Ice", "Void", "Star",
        "Crimson", "Azure", "Golden", "Silver", "Emerald", "Obsidian", "Royal", "Mystic", "Pixel", "Ultra"
    )
    private val nouns = listOf(
        "Knight", "Wolf", "Dragon", "Ninja", "Mage", "Fox", "Ghost", "Hunter", "King", "Blade",
        "Phoenix", "Titan", "Scout", "Wizard", "Reaper", "Pilot", "Ranger", "Knight", "Viper", "Hero"
    )

    val featuredSkins: List<OnlineSkinItem> by lazy {
        val seen = HashSet<String>(1400)
        val result = ArrayList<OnlineSkinItem>(1200)

        fun addUnique(item: OnlineSkinItem) {
            val key = item.username.lowercase()
            if (seen.add(key)) {
                result.add(item)
            }
        }

        curatedFeatured.forEach(::addUnique)

        categoryPools.forEach { (category, names) ->
            names.forEach { name ->
                val model = if (category == "Anime" && name in setOf("Sakura", "Nami", "Robin", "Nezuko", "Mikasa", "Asuna", "Miku", "Rem", "Ram", "Emilia", "ZeroTwo", "Hinata", "Lucy", "Erza")) {
                    SkinModel.SLIM
                } else {
                    SkinModel.CLASSIC
                }
                addUnique(OnlineSkinItem(username = name, displayName = name, category = category, model = model))
            }
        }

        // Expand with clean themed combinations so the catalog always exceeds 1,000+ unique skins
        // without downloading anything upfront.
        val categories = listOf("PvP", "Fantasy", "Cyber", "Space", "Elements")
        var idx = 0
        for (adj in adjectives) {
            for (noun in nouns) {
                val combined = "$adj$noun"
                val cat = categories[idx % categories.size]
                addUnique(OnlineSkinItem(username = combined, displayName = "$adj $noun", category = cat))
                idx++
            }
        }

        result
    }

    val categories: List<String> = listOf("All", "Creator", "PvP", "Fantasy", "Cyber", "Space", "Elements", "Mobs", "Anime", "Classic")
}
