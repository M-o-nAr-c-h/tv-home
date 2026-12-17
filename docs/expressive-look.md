# "Expressive" look (replaces OLED Black)

> **Historical note.** Kept for reference as written at the time; M-o-nAr-c-h 1.0 is the final version and
> the app may differ in places. The README describes how it works now.

Material 3 Expressive (2025) ideas, adapted for a 10-foot TV screen (960 × 540 dp). This describes the
first Expressive design; it has since become Expressive+, where focused tiles morph into new shapes.

## Goal
A showcase home screen that feels like Google's new design language, but is brighter and more alive than
OLED Black ("too dark"). It keeps M-o-nAr-c-h's rules: every app reachable, nothing clipped, crisp art.

## Design rules
| M3 Expressive idea | On the TV |
|---|---|
| Shape contrast, not one radius everywhere | hero card 32 dp · photo window 48 dp (near pill) · tiles 16 dp · toolbar fully round |
| Shape morphing on selection | the focused tile's corners morph 16 → 28 dp |
| Spring motion (spatial vs effects) | movement uses a light overshoot spring; colour and opacity use plain fades; with animations off, small and quick |
| Emphasised type | app name 34 sp bold; sections in sentence case ("Your apps"), no all-caps eyebrows |
| Tonal surfaces, not pure black | surface #111418 with a soft neon tonal glow; containers #1B1F26 / #222831 |
| Containment and grouping | each app row sits in its own rounded group container |
| Floating toolbar | clock, date and Settings in one floating pill, top right |
| Primary colour roles | primary = neon #6FD3FF, on-primary #00344A, primary container 0x296FD3FF |
| Accessible focus | the neon ring (shape and colour, not colour alone), with targets ≥ 48 dp |

## Done means (pass/fail)
1. "Expressive" is in the Themes list where OLED Black was; OLED Black is gone.
2. A TV whose saved look is `oled` (config.json or a pick on the TV) opens Expressive and doesn't fall back to Glass.
3. Screenshot shows: a floating pill toolbar, a hero with a 48 dp photo window, and two grouped rows.
4. The focused tile morphs its corners and shows the neon ring, and nothing is clipped at the group edge.
   Moving right through a whole row keeps the focused tile fully inside its group.
5. Hero name, chip and banner update as focus moves; long names are shortened with "…".
6. Nothing overlaps or runs off the 1920 × 1080 screen; the bottom group ends above the screen edge.
7. Volume bar and Sources use neon on this look.
8. 0 FATAL in logcat after opening it and moving through both rows.
9. The Themes screen preview image for Expressive is a real screenshot with no personal data (no city or weather).
