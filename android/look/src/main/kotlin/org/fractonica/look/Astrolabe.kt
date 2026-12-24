package org.fractonica.look

/** Astrolabe: obsidian, engraved hairlines and one cold light (design/astrolabe/DESIGN.md §2-4). The default. */
internal fun astrolabeTheme() = Theme(
    name = "astrolabe",
    palette = Palette(
        void = token(0x040506),
        plate = token(0x0B0E12),
        etch1 = token(0x12161B),
        etch2 = token(0x262D36),
        etch3 = token(0x48525E),
        ash = token(0x8D96A3),
        bone = token(0xE9ECF0),
        lumen = token(0x8DF3E9),
        lumenMid = token(0x4BB3AB),
        lumenDim = token(0x245A57),
        lumenEtch = token(0x1A4543),
        lumenMajor = token(0x35807A),
        now = token(0x8DF3E9),
        nowCore = token(0xFFFFFF),
        sol = token(0xFFD60A),
        solDim = token(0x7D6A12),
        solLabel = token(0xA08918),
        solEmpty = token(0x2A2616),
        hAlpha = token(0xFF4A3A),
        earth = token(0x8D96A3),
        between = token(0x5B6572),
        majorLabel = token(0x6F7985),
        majorName = token(0xB9C0C9),
        seal = token(0x7A8491),
        listText = token(0xC4CAD2)
    ),
    type = Typography(
        reading = Face.System,
        engraved = Face.Engraved,
        earth = Face.System,
        readingWeight = Weight.THIN,
        valueWeight = Weight.LIGHT,
        earthWeight = Weight.REGULAR,
        engravedWeight = Weight.MEDIUM,
        engravedTracking = 0.24f,
        dateTracking = 0.30f,
        engravedHasGreek = false
    ),
    line = LineWeights(
        hairline = 0.5f,
        engraving = 0.75f,
        carrierLit = 0.9f,
        counterMajor = 0.8f,
        counterMinor = 1.0f,
        currentSlotFactor = 1.2f,
        tick = 0.8f,
        sigil = 1.0f,
        heroPhone = 1.4f,
        heroDesktop = 1.7f,
        heroToCome = 0.9f,
        nested = listOf(0.75f, 0.6f, 0.5f),
        nestedOpacity = listOf(0.95f, 0.6f, 0.5f)
    ),
    glow = Glow(radiusPhone = 2.4f, radiusDesktop = 3.2f, arc = 0.42f, glyph = 0.35f, now = 0.9f, planet = 0.5f),
    // The lab's: ocean etch2, land ash at 62 % over it, night void at
    // 78 % over the day (lifted a little off the plate), the shadow void.
    globe = Globe(
        light = 0xE9ECF0, dark = 0x0A0C10, penumbra = 0.28, umbra = 1.0,
        limb = 0x48525E, mirror = 0x8D96A3, mark = 0xE9ECF0
    )
)
