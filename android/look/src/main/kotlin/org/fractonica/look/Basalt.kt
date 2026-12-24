package org.fractonica.look

/** Basalt: warm stone, bone engraving, serif (design/tablet/DESIGN.md §2-4). Selected with `--theme basalt`; there is no control for it. */
internal fun basaltTheme() = Theme(
    name = "basalt",
    palette = Palette(
        void = token(0x0B0907),       // basalt0
        plate = token(0x241E18),      // basalt2, the raking light
        etch1 = token(0x1D1914),      // between basalt1 and seam = machining marks
        etch2 = token(0x2E2821),      // seam
        etch3 = token(0x6A5E4D),      // uncut
        ash = token(0x9D917B),        // dim
        bone = token(0xECE2CC),
        lumen = token(0xECE2CC),      // carved = bone
        lumenMid = token(0xC4BAA4),   // bone at about 80 % on the field
        lumenDim = token(0x857A67),   // faint
        lumenEtch = token(0x6A5E4D),  // uncut
        lumenMajor = token(0x9D917B), // dim
        now = token(0xE6B54E),        // gold = the present
        nowCore = token(0xFFF3D6),
        sol = token(0xE6B54E),        // gold = the Sun
        solDim = token(0x8A6C2F),
        solLabel = token(0xA9853A),
        solEmpty = token(0x2E2821),   // seam
        hAlpha = token(0xFF4A2E),
        earth = token(0x6CBCAA),      // verdigris
        between = token(0x857A67),    // faint
        majorLabel = token(0x857A67),
        majorName = token(0xC4BAA4),
        seal = token(0x857A67),       // faint
        listText = token(0xC4BAA4)
    ),
    type = Typography(
        reading = Face.Serif,
        engraved = Face.Engraved,
        earth = Face.SerifItalic,
        readingWeight = Weight.REGULAR,
        valueWeight = Weight.REGULAR,
        earthWeight = Weight.REGULAR,
        engravedWeight = Weight.REGULAR,
        engravedTracking = 0.26f,
        dateTracking = 0.30f,
        engravedHasGreek = false
    ),
    line = LineWeights(
        hairline = 0.5f,
        engraving = 0.8f,
        carrierLit = 1.0f,
        counterMajor = 0.8f,
        counterMinor = 1.0f,
        currentSlotFactor = 1.3f,
        tick = 0.9f,
        sigil = 1.0f,
        heroPhone = 2.1f,
        heroDesktop = 2.4f,
        heroToCome = 1.1f,
        nested = listOf(1.05f, 0.7f, 0.5f),
        nestedOpacity = listOf(0.9f, 0.75f, 0.6f)
    ),
    // Only what is "now" glows on the tablet.
    glow = Glow(radiusPhone = 3.0f, radiusDesktop = 3.6f, arc = 0f, glyph = 0f, now = 0.9f, planet = 0f),
    // Astrolabe's rule in this palette = ocean the seam, land dim at 62 %
    // over it, night basalt0 at 78 % over the day, the shadow basalt0.
    globe = Globe(
        light = 0xECE2CC, dark = 0x120F0C, penumbra = 0.28, umbra = 1.0,
        limb = 0x6A5E4D, mirror = 0x9D917B, mark = 0xECE2CC
    )
)
