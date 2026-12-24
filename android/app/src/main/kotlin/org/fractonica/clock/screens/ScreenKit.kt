package org.fractonica.clock.screens

/**
 * **The contract of a screen: read this before adding one.**
 *
 * A screen is a `@Composable fun <Name>Screen()` in `screens/<name>/<Name>Screen.kt` that [RootView] shows over the whole
 * display, under the shared chrome (sigils, mode toggle, NOW return mark, live line: do not draw those). It takes no
 * arguments. NOW, CLOCK and SETTINGS are worked examples.
 *
 * What it reads:
 *
 *     val model = LocalAppModel.current
 *         model.clock            Catalogue.saros141: ask it everything
 *         model.instant          the moment to show (the cursor, else now)
 *         model.now, .cursor, .isAtNow, .isInCatalogue
 *         model.scrub(to)        moves the cursor (clamps to the catalogue); .returnToNow()
 *                                (more ways to move it: model/AppModelTimeTravel.kt)
 *         model.mode             Pure, Earth        (.setMode, .toggleMode)
 *         model.focus            the instrument's level, 0...13    (.setFocus, .stepFocus)
 *         model.lensLevel        the rung the lens inspects, 0...62 (.openLens(on), .setLensLevel)
 *         model.screen           set it to navigate
 *         model.timeZone         Earth mode's zone
 *     val space = LocalDesignSpace.current    space.layout (Phone, Desktop), scale, designPoint(pixels, density)
 *     val theme = LocalTheme.current          the token table (inside a canvas: `theme`, `palette`)
 *     LocalReduceMotion.current               pass it to Motion.X.spec(reduceMotion); MotionCanvas does so itself
 *
 * **Time composes nothing.** `now` moves up to thirty times a second. `model.instant` read in the body of a composable
 * composes it again at every tick; read it in the drawing instead, through a reading that is remembered:
 *
 *     val reading by remember(model) { derivedStateOf(referentialEqualityPolicy()) { XReading.read(model.clock, model.instant, …) } }
 *     DesignCanvas { XRenderer.draw(reading, ink = this) }        // a tick draws this canvas again, nothing else
 *
 * What the layout of a screen does need of the moment (how many rows there are, whether it is in the catalogue) is a small
 * `derivedStateOf` of its own with a `data class` that is equal until something really changes.
 *
 * How it draws: in DESIGN coordinates (393 × 852 phone, 1280 × 800 desktop), on canvases stacked in a box that fills the
 * display:
 *
 *     Box(Modifier.fillMaxSize().onScrollWheelStep(model::stepFocus)) {
 *         PlateView(center, firstRadius)                              the ground (first layer)
 *         DesignCanvas { … }                                          a drawing; `this` is the Ink
 *         MotionCanvas(value, Motion.Zoom) { x -> … }                 a drawing that follows an animated value
 *         LimbControl(level, onLevel, selectable, shape)              the limb, curved or straight
 *         Box(Modifier.designFrame(rect).pressed("Label", identifier = "x") { … })              a hit area with its element
 *         Box(Modifier.designFrame(rect).spoken("Label", "x") { "its value" })                  an element alone
 *         Box(Modifier.designFrame(rect).adjustable("Label", value, "x") { step -> … })         an adjustable element
 *     }
 *
 * `designFrame` comes FIRST in the chain. The value of `spoken` is a lambda read by the semantics, so it may follow the
 * clock. A later sibling lies over an earlier one and takes the touches where it has a `pointerInput` or is `pressed`.
 *
 * Renderers are `object`s of functions whose last parameter is the `ink: Ink` (`drawing/`): NestRenderer, GlyphRenderer,
 * CounterRingRenderer, SealRenderer, LimbRenderer, SigilRenderer, PlateRenderer, GlobeRenderer, Marks. The whole instrument at
 * any size: `InstrumentRenderer.draw(reading, InstrumentGeometry(InstrumentMetrics.inspector(center, radius), focus), ink = this)`.
 *
 * What covers the display (a composer, a camera, a player) is a [org.fractonica.clock.screens.chrome.FullScreenCover]: the
 * root shows it over the chrome, wherever in the tree it was asked for.
 *
 * Rules: every number and name comes from the kit (build a small `…Reading` from `model.clock` at `model.instant`, like
 * `NowReading`); no colour or font outside the theme; in pure mode build no Earth text at all.
 */
private object ScreenKit
