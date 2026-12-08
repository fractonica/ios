import CFractonica

// THE NAMES OF HELIONS (SPEC §15.7): each of the 77 Helions of a Nuclide
// bears a name, the generations of Luke 3:23–38 read forward, Adam (1η) to
// Jesus (77η). A name Luke repeats carries a Roman numeral counted from Adam
// (`Joseph I` 42, `Joseph II` 70, `Joseph III` 76), so every name is
// different. The name goes beside the Helion's number, never instead of it:
// no date form writes it and the parser does not read it.
//
//   by number           Fractonica.helionName(34)   "Jesse"
//   of a date           date.helionName              "Jesse" at vector A

extension Fractonica {
    /// The name of the Helion numbered `number` in its Nuclide
    /// (`frc_format_helion_name`): `"Adam"` (1), `"Abraham"` (21), `"Jesse"`
    /// (34), `"David"` (35), `"Joseph III"` (76), `"Jesus"` (77). Plain
    /// ASCII, at most 13 characters (`"Mattathias II"`); a display may set it
    /// in capitals.
    /// - Returns: `nil` for a number outside 1...77.
    public static func helionName(_ number: Int) -> String? {
        try? CoreText.make { frc_format_helion_name(UInt8(clamping: number), $0, $1) }
    }
}

extension FractonicaDate {
    /// The name of the Helion the date is in: ``Fractonica/helionName(_:)``
    /// of ``eta``. `nil` only for a date whose `eta` is outside 1...77 (a date
    /// the core returned always has a name).
    public var helionName: String? { Fractonica.helionName(eta) }
}
