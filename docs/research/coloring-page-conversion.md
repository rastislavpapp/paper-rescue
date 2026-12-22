# Turning an image into a coloring page

Findings from December 2026, and where to pick up. Version C below is what the app does, in plain
Kotlin: start at `toColoringPage` in `coloringpage/ColoringPage.kt`.

## Current state (22 December 2026)

- **Done**: version C is ported to Kotlin and the app uses it. The JavaScript prototype is deleted.
- **Checked**: same pixels as the prototype on all four images, all tests pass, the debug app builds.
- **Not checked**: anything on a phone, including speed and memory. No images beyond those four.
- **Not committed**: all of it sits as uncommitted changes on `initial-setup` in the normal project
  folder: the code, the tests, this document, and small edits to `README.md` and `.gitignore`.
- **Continue with**: "Next step" below.

The code is in `app/src/main/kotlin/io/github/rastislavpapp/paperrescue/coloringpage/`:

| File | What it does |
|---|---|
| `ColoringPage.kt` | The whole conversion, step by step. Start here |
| `ColorBorders.kt` | Finds where the color changes sharply |
| `DrawnOutlines.kt` | Decides which drawn outlines become one line. The hardest part |
| `Thinning.kt` | Thins shapes to one-pixel lines, removes short twigs |
| `Mask.kt`, `Layer.kt` | Helpers for working on pixels |

The main settings are constants at the top of these files. To check everything, run
`./gradlew assembleDebug test`. Before and after pictures are in `.test-data/results/`: the `.png`
files come from the Kotlin code, the `.jpg` files compare the prototype before and after the outline
step.

Nothing in `.claude/worktrees/` is needed to continue. The deleted prototype is still on the local
branch `claude/coloring-page-research`, without the outline step.

## Goal and limits

- **Images**: mostly characters from kids' TV shows and films. Some have drawn outlines, often
  colored ones (Peppa Pig); others are 3D-animated and mostly have none (Paw Patrol). Realistic
  photos are not a goal.
- **No AI-generated content** ([ADR 0001](../adr/0001-no-generative-ai.md)).
- Everything runs on the phone. The app is GPL-3.0-or-later and headed for F-Droid, so plain
  Kotlin is preferred over a native library or a second toolchain.

## Versions tried

These were compared in a throwaway web page, since deleted. Every image is first scaled to 1400 px on
its long side, so the pixel settings mean the same for all of them.

| Version | Method |
|---|---|
| A | Grayscale, then one cutoff for the whole image |
| B | Black where a pixel is clearly darker than its surroundings |
| C | Borders where the color changes sharply, redrawn with one even pen |

C in steps: blur each color channel, find edges on the strongest channel (Canny), replace the two
borders of each drawn outline with one center line (see below), thin to one pixel, remove short twigs
and short lines, draw with an even pen, then add small, very dark areas (pupils) as solid black.

### Results on three web images (300 to 860 px wide)

| Image | A | B | C |
|---|---|---|---|
| Peppa Pig | Only pupils and shoes | Dress and face partly, no head | Clean, outlines closed, a few small twigs |
| Paw Patrol group | Dark blobs, light pups vanish | Recognizable, heavy | Good in the middle, small pups cluttered |
| Bluey scene | Mostly lost | Heavy, crowded | Characters clear, background too busy |

These are judgments by eye on three images, not measurements.

**C is the direction to continue.** A and B fail because these characters mostly have no black
outlines.

### Drawn outlines become one line

A strip between two borders becomes one center line only if all of these hold. Everything else keeps
its borders.

- It is at most 28 px wide, and at most twice the usual outline width in the same image.
- Its two borders face each other. Faint borders count too, which is what closes gaps.
- It is clearly darker than both sides in one color channel, and not lighter than both sides overall.
  The second part keeps light shapes, such as Peppa's arms, as shapes.
- Its width stays even. A pen has an even width, a shadow does not. **This rule matters most**:
  without it, Paw Patrol turned into honeycomb again.
- It is long compared to its width.

Compared by eye with C without this step:

| Image | Better | Worse or still wrong |
|---|---|---|
| Peppa Pig | Head and ears closed, snout outline appears, mouth is one line | Small twigs at the ears and by the tail, a small loop at one dress corner and at both mouth ends |
| Paw Patrol | Some double lines gone (mouths, hat brims) | Little change overall; a few details simplified, such as the lamp on the red helmet |
| Bluey | Thinner, cleaner outlines on the characters and hedges | Background as busy as before; a few extra short lines near Bluey's tail |
| Made-up dog, drawn by the prototype | No double outlines | A small box where the badge touches the head |

The numbers were tuned on these same four images, so new images may do worse.

The Kotlin port gave exactly the same pixels as the web page on all four images. It took about 0.3 s
for each on a desktop computer. Speed on a phone is not measured yet.

The decision is our own. From VectorCraft it takes only the idea of keeping long, thin pieces; no
code was copied, so no license notice is needed for it.

### What did not work

- **Filling every narrow dark strip** (a black-hat filter on each channel) to catch colored
  outlines: it also filled every narrow dark area.
- **One global "merge lines closer than" setting**: 16 px closes Peppa's gaps, but turns detailed
  images into honeycomb. Even 6 px damages badges and small faces. The setting is gone.
- **Color areas only** (paint by numbers, tried on a photo of a frog): closed shapes, but ragged
  blobs on anything shaded.

### Open problems in C

1. Small leftovers where outlines meet or end: twigs, loops and slight bends.
2. Small gaps remain in images without drawn outlines, so some shapes are not closed.
3. Soft color differences are missed (Peppa's cheek).
4. Busy backgrounds need a "less detail" choice.
5. Lines are jagged when printed: the work is done at 1400 px, and A4 at 300 dpi is 3508 px.

## Next step

1. Try it on a phone, with a few more images, mainly single characters.
2. Remove the leftover twigs and loops. VectorCraft's `centerline/graph.rs` may help; it was
   not looked at while writing the outline step.
3. Smooth the lines when scaling up for print. The result is 1400 px on its long side now.
4. Add one "detail" slider.

## Code we can build on

All of these licenses allow use in a GPL-3.0-or-later app. For MIT and Apache-2.0 code, including a
Kotlin port of it, keep the copyright and license notices.

| Project | License | Useful for |
|---|---|---|
| [VectorCraft](https://github.com/storytold/vectorcraft) (Rust) | MIT or Apache-2.0 | Narrow or wide decision, center lines, twig removal, curves |
| [Coherent Line Drawing](https://github.com/SSARCandy/Coherent-Line-Drawing) (C++) | MIT | Pen-like strokes that follow edges; outlines come out broken |
| [Paint by numbers generator](https://github.com/drakarah/paintbynumbersgenerator) (TypeScript) | MIT | Closed shapes with smooth shared borders |
| [fast-paint-by-numbers](https://github.com/ianho7/fast-paint-by-numbers) (Rust) | MIT | Similar approach to the one above |
| [PintaMundo](https://github.com/dromero001/PintaMundo) (Kotlin) | MIT | The same job in plain Kotlin: `logica/ALineas.kt` |
| [VTracer](https://github.com/visioncortex/vtracer) (Rust) | MIT | Turning shapes into smooth vector outlines |

In VectorCraft, look at `crates/trace/src/`:

- `centerline.rs`: its opening comment describes the whole method. `arms` finds the thin features
  of a wider shape.
- `centerline/distance.rs`: distance to the nearest edge, used to measure width.
- `centerline/thin.rs`: thinning to one pixel.
- `centerline/graph.rs`: joining lines and removing twigs.

We have not run this code. The project says it is a clean-room work, not based on Adobe's code; we
have not verified that.

Ruled out: [Informative Drawings](https://github.com/carolineec/informative-drawings) (a generative
model, see ADR 0001), [PiDiNet](https://github.com/hellozhuo/pidinet) (research use only), and
OpenCV (its Android package is about 120 MB before splitting by device, for a few filters we can
write ourselves).

## Test images

Put them in `.test-data/`, which git ignores. They show copyrighted characters and this repository
is public, so keep them, and conversions of them, out of commits, issues and screenshots.
