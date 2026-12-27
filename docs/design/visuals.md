# Visuals: one app, built five ways

Asked by the owner on 2026-12-26: "I want to be able to switch between
visuals, but not just color tint - structurally different implementation. Lets
try these 2: 1. classic ios 2. old school terminal". Built the same day on the
branch `visuals`. The same day, after seeing them: "looks great! Lets add few
more: 1. vanilla ios27 - just stock modern ios visuals 2. paper - analog one
that feels like a dossier/doc/report" (sections 4 and 5).

## 1. What a visual is

`Visual` (`App/Visuals/Visual.swift`): `astrolabe` (the app as designed),
`classic` (the first iPhones), `terminal` (a character terminal),
`vanilla` (the installed system's own controls), `paper` (a dossier). It is chosen
under SETTINGS in each of them, and kept. A visual has its own pages, its own
navigation and its own controls. It has no words or numbers of its own: every
page is made from the same readings (`Model/Readings`) of the same `AppModel`.
So the screen, the moment, the level, the mode and the open board stay as they
are when the visual changes, and PURE stays free of Earth text in all of them.

| | astrolabe | classic | terminal |
|---|---|---|---|
| getting about | a row of sigils, the limb | a tab bar, a springboard for CLOCK, back buttons | a prompt, two rows of keys, numbered menus |
| NOW | the instrument | a lock screen: the reading, the Earth behind, notices, a slide whose knob stands at the cycle's phase | block digits, the Earth in characters, bars, countdowns |
| LADDER | a wheel | a plain table by band | a list with dotted leaders |
| LENS | the inspector | a contact's card | a printout |
| WAVE | the wave and its tumblers | a chart to drag and a wheel of nine drums | a plot in characters, `[ - ]` and `[ + ]` for each term |
| SEQUENCE | a wheel | an address book with an index at its edge | a numbered list by ζ |
| NUCLIDE | the flower | rings and progress bars | bars, and the Earth's path on an 8 × 8 board |
| JOURNAL | a timeline | mail, and an entry on yellow note paper | a log; `read`, `find`, `edit`, `delete` |
| SETTINGS | a page of buttons | grouped cells, a switch, a tick | numbered choices |

| | vanilla | paper |
|---|---|---|
| getting about | the system's tab bar, stacks and back swipe | index tabs down the folder's right edge, "Contents" at a sheet's head |
| NOW | a form with the Earth, a slider, rows of what is next | a report: boxes, a clipped photograph, sentences, a ruler and a pen, a rubber stamp |
| LADDER | a searched list by band | a ruled table, the chosen rung under a marker |
| LENS | a form | an index card with others behind it |
| WAVE | Swift Charts, steppers, a date picker in Earth mode | squared paper that is pulled past a pen's wave, boxes with arrows |
| SEQUENCE | a searched list, scrolled to the running name | a register, the names that have run struck out |
| NUCLIDE | two rings of sectors and progress bars | a tally of boxes, crossed and shaded |
| JOURNAL | a list with search, pull to refresh, swipes; a form to write in | a log with clipped pictures; an entry is a statement |
| SETTINGS | a form | a form to tick |

## 2. What is not built for each

- **HUB, ALARMS, STANDBY, DEVICE and BOARDS** (its three pages) and the journal's
  composer are *carried*: the instrument's own page, set with the visual's
  tokens, between the visual's bars (`CarriedPage`). They work; they do not
  yet look as if made for that visual. `vanilla` is the exception: it has forms
  of its own for all of them and for the composer, and only an instrument's page
  (made from the hub's catalog) is the instrument's, in the system's colours.
- **What covers the app or goes into a file** looks the same in every visual
  (`AppModel.coverTheme`): the story camera, the strip burnt into a story, the
  player, a call, a camera's picture, the screen the hub draws on. A story
  filmed under the terminal is the same file as one filmed under the
  instrument.
- The small app Fractonica Device, the Android apps and the icon have no visuals.

## 3. The terminal

`TermPrograms` makes each page from readings as lines of text (`TermLine`), 46
columns on a phone and up to 100 in a window. It is a pure function, so the
tests read the pages as text: no line is wider than its columns, and no line of
PURE has Earth text.

Every press types a command; whatever can be pressed can be typed
(`TermCommand`, `help` lists them). `TerminalShell` runs them and says what
came of it. `delete` asks, and only `yes` right after it deletes. The cursor
does not blink: nothing in the app does.

## 4. Vanilla

`RootView` shows `VanillaApp` in place of the pages, the chrome and the swipe
back of the other visuals: one `TabView`, one `NavigationStack` in each tab.
`AppModel.screen` stays the one truth: `VanillaPlace.of` says which tab and
which stack a screen is, and a stack that a person pops writes the screen back.
A tab keeps what it had pushed and, pressed again, shows its own page.

Everything follows the system: light and dark, its text size, its glass (from
iOS 26 on). Three things do not:

- **No per cent.** A progress bar and a slider would say their value in per
  cent aloud; `accessibilityValue` gives the place ("4 of 5") instead.
- **The status bar stays hidden**: it shows an Earth clock (rule 3). The
  scanner, the composer and the camera cover the whole screen for the same
  reason, and are no sheets.
- **The Earth** is the clock's own picture, in one set of colours for both.

`--snapshot` cannot draw it (`ImageRenderer` does not draw the system's lists
and bars): look at it on a simulator (`Tools/simulator-shots.sh`).

## 5. Paper

Type is typed (Courier New), headings are American Typewriter. Whatever is
added by hand is the state of things: a ring round the level, a marker over
what is chosen, a cross in a box, a pen's line up to the phase. In Earth mode
the translations are written on the sheets by hand (`PaperNote`), so Earth is
a note on the clock's document and never its type. Another moment hangs a red
slip on the sheet, which leads back.

The fibres of the paper and the unevenness of the pen are the same every time:
nothing is random, so snapshots repeat. Carried pages are set in one column, a
phone's, in a window too.

## 6. The safe area

The first two were the first pages with bars at the screen's edges, and they showed
that `RootView` had always been told a safe area of zero: it measured inside
`ignoresSafeArea()`. It now measures outside, and `DesignSpace.safeArea` has
the real edges. The instrument looks the same on an iPhone 17 Pro, for its
design has empty bands of its own.

## 7. For work on this

- `--visual astrolabe|classic|terminal|vanilla|paper` on any launch, also with `--snapshot`.
  A pinned launch (rule 11) shows the instrument unless it names another, and
  keeps nothing.
- Colours and faces: `Theme+Classic.swift` (`ClassicPaint`),
  `Theme+Terminal.swift` (`TermFace`), `Theme+Vanilla.swift` (`SystemColor`),
  `Theme+Paper.swift` (`PaperInk`).
- Tests: `AppTests/VisualTests.swift`, `AppUITests/VisualUITests.swift`.
- Another visual: a case of `Visual`, its token table, its pages and its
  chrome in `VisualPage` and `VisualChrome`. It may carry every page to begin with.
