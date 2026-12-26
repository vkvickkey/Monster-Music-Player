package com.madmax.player.core.ui

/**
 * 68 original two-tone gradient accent presets for MadMax's Proxima-inspired design system.
 * Pure Kotlin (no Android dependencies) so the catalog can be verified in unit tests.
 * Colors are stored as opaque ARGB ints (0xFFRRGGBB).
 */
object GradientAccentCatalog {

    data class Preset(val name: String, val primaryArgb: Int, val secondaryArgb: Int)

    /** 68 curated original gradient accent pairs spanning warm, cool, neon, pastel, and monochrome tones. */
    val ALL: List<Preset> = listOf(
            // Warm reds & corals (1-8)
            Preset("Solar Flare", 0xFFFF512F.toInt(), 0xFFDD2476.toInt()),
            Preset("Ember Glow", 0xFFFF6A4D.toInt(), 0xFFC72C41.toInt()),
            Preset("Coral Pulse", 0xFFFF7E67.toInt(), 0xFFFFB085.toInt()),
            Preset("Velvet Ruby", 0xFFD92652.toInt(), 0xFF8E1B43.toInt()),
            Preset("Crimson Dusk", 0xFFE63946.toInt(), 0xFF9B2226.toInt()),
            Preset("Scarlet Mist", 0xFFFF4D6D.toInt(), 0xFFC9184A.toInt()),
            Preset("Sunset Drift", 0xFFFF7B54.toInt(), 0xFFFFB26B.toInt()),
            Preset("Terracotta", 0xFFE07A5F.toInt(), 0xFFF2CC8F.toInt()),

            // Oranges, ambers & golds (9-16)
            Preset("Tangerine Wave", 0xFFFF8C00.toInt(), 0xFFFFC107.toInt()),
            Preset("Amber Silk", 0xFFF59E0B.toInt(), 0xFFD97706.toInt()),
            Preset("Honey Gold", 0xFFFFB703.toInt(), 0xFFFB8500.toInt()),
            Preset("Copper Ridge", 0xFFDA723C.toInt(), 0xFF913535.toInt()),
            Preset("Apricot Sky", 0xFFFFA585.toInt(), 0xFFFFEDA0.toInt()),
            Preset("Saffron Beat", 0xFFFF9F1C.toInt(), 0xFFFFBF69.toInt()),
            Preset("Molten Brass", 0xFFE9C46A.toInt(), 0xFFF4A261.toInt()),
            Preset("Warm Ochre", 0xFFD68C45.toInt(), 0xFFFFC971.toInt()),

            // Greens, limes & mints (17-26)
            Preset("Electric Lime", 0xFFAACC00.toInt(), 0xFF55A630.toInt()),
            Preset("Acid Mint", 0xFF7AE582.toInt(), 0xFF25A18E.toInt()),
            Preset("Neon Moss", 0xFF80ED99.toInt(), 0xFF38A3A5.toInt()),
            Preset("Emerald Echo", 0xFF10B981.toInt(), 0xFF047857.toInt()),
            Preset("Jade Horizon", 0xFF2EC4B6.toInt(), 0xFF1B998B.toInt()),
            Preset("Forest Pulse", 0xFF52B788.toInt(), 0xFF2D6A4F.toInt()),
            Preset("Matcha Mist", 0xFF95D5B2.toInt(), 0xFF40916C.toInt()),
            Preset("Cyber Sage", 0xFF64DFDF.toInt(), 0xFF48BFE3.toInt()),
            Preset("Seafoam Glow", 0xFF72EFDD.toInt(), 0xFF56CFE1.toInt()),
            Preset("Lagoon Breeze", 0xFF00B4D8.toInt(), 0xFF90E0EF.toInt()),

            // Cyans, aquas & blues (27-38)
            Preset("Arctic Cyan", 0xFF00F5D4.toInt(), 0xFF00BBF9.toInt()),
            Preset("Glacier Blue", 0xFF4CC9F0.toInt(), 0xFF4361EE.toInt()),
            Preset("Skyline", 0xFF38BDF8.toInt(), 0xFF2563EB.toInt()),
            Preset("Azure Drift", 0xFF0096C7.toInt(), 0xFF023E8A.toInt()),
            Preset("Cobalt Spark", 0xFF3A86FF.toInt(), 0xFF004E98.toInt()),
            Preset("Pacific Tide", 0xFF219EBC.toInt(), 0xFF023047.toInt()),
            Preset("Ice Breaker", 0xFF90E0EF.toInt(), 0xFF0077B6.toInt()),
            Preset("Sapphire", 0xFF2563EB.toInt(), 0xFF1E3A8A.toInt()),
            Preset("Cerulean", 0xFF0EA5E9.toInt(), 0xFF6366F1.toInt()),
            Preset("Deep Current", 0xFF1D4ED8.toInt(), 0xFF06B6D4.toInt()),
            Preset("Storm Surge", 0xFF3B82F6.toInt(), 0xFF1E40AF.toInt()),
            Preset("Neon Tide", 0xFF00C6FF.toInt(), 0xFF0072FF.toInt()),

            // Indigos, violets & purples (39-50)
            Preset("Indigo Wave", 0xFF6366F1.toInt(), 0xFF4338CA.toInt()),
            Preset("Ultra Violet", 0xFF7B2CBF.toInt(), 0xFF3C096C.toInt()),
            Preset("Amethyst", 0xFF9D4EDD.toInt(), 0xFF5A189A.toInt()),
            Preset("Lavender Haze", 0xFFC77DFF.toInt(), 0xFF7B2CBF.toInt()),
            Preset("Iris Bloom", 0xFF818CF8.toInt(), 0xFFA78BFA.toInt()),
            Preset("Twilight", 0xFF6D28D9.toInt(), 0xFF2563EB.toInt()),
            Preset("Cosmic Dusk", 0xFF4F46E5.toInt(), 0xFFEC4899.toInt()),
            Preset("Prism Glow", 0xFF8B5CF6.toInt(), 0xFF06B6D4.toInt()),
            Preset("Orchid Fade", 0xFFC084FC.toInt(), 0xFFF472B6.toInt()),
            Preset("Royal Velvet", 0xFF7E22CE.toInt(), 0xFFDB2777.toInt()),
            Preset("Nebula Core", 0xFF5B21B6.toInt(), 0xFF9333EA.toInt()),
            Preset("Nightshade", 0xFF4C1D95.toInt(), 0xFF312E81.toInt()),

            // Pinks, magentas & roses (51-58)
            Preset("Rose Quartz", 0xFFF43F5E.toInt(), 0xFFFB7185.toInt()),
            Preset("Magenta Rush", 0xFFEC4899.toInt(), 0xFFBE185D.toInt()),
            Preset("Sakura Mist", 0xFFFF8FAB.toInt(), 0xFFFFB3C6.toInt()),
            Preset("Berry Fizz", 0xFFD946EF.toInt(), 0xFFEC4899.toInt()),
            Preset("Neon Flamingo", 0xFFFF006E.toInt(), 0xFF8338EC.toInt()),
            Preset("Blush Silk", 0xFFFDA4AF.toInt(), 0xFFF472B6.toInt()),
            Preset("Fuchsia Pulse", 0xFFE879F9.toInt(), 0xFFC026D3.toInt()),
            Preset("Crimson Petal", 0xFFBE123C.toInt(), 0xFFE11D48.toInt()),

            // Signature duotones & monochromes (59-68)
            Preset("Aurora Borealis", 0xFF00F5D4.toInt(), 0xFF9B5DE5.toInt()),
            Preset("Vaporwave", 0xFFFF71CE.toInt(), 0xFF01CDFE.toInt()),
            Preset("Synthwave", 0xFFFF2A6D.toInt(), 0xFF05D9E8.toInt()),
            Preset("Miami Heat", 0xFFF72585.toInt(), 0xFF4CC9F0.toInt()),
            Preset("Citrus Berry", 0xFFFFBE0B.toInt(), 0xFFFF006E.toInt()),
            Preset("Golden Hour", 0xFFFBBF24.toInt(), 0xFFEF4444.toInt()),
            Preset("Platinum Mist", 0xFFE2E8F0.toInt(), 0xFF94A3B8.toInt()),
            Preset("Graphite Ice", 0xFFCBD5E1.toInt(), 0xFF64748B.toInt()),
            Preset("Warm Pearl", 0xFFF5F5F4.toInt(), 0xFFA8A29E.toInt()),
            Preset("Silver Lining", 0xFFD4D4D8.toInt(), 0xFF71717A.toInt())
    )

    fun findByName(name: String): Preset? = ALL.firstOrNull { it.name == name }
}
