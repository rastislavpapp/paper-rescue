# Turning an image into a coloring page

Findings from December 2026, and where to pick up. Version C below is what the app does, in plain
Kotlin: start at `toColoringPage` in `coloringpage/ColoringPage.kt`.

## Current state (23 December 2026)

- **Done**: version C in Kotlin, with twig removal and curve smoothing ported from VectorCraft,
  and only pupils and similar small areas left solid black. Weak lines in a crowd are removed as texture.
- **Checked**: by eye on fourteen images; all tests pass, the debug app builds.
- **Not checked**: anything on a phone, including speed and memory.
- **Continue with**: "Next step" below.

The code is in `app/src/main/kotlin/io/github/rastislavpapp/paperrescue/coloringpage/`:

| File | What it does |
|---|---|
| `ColoringPage.kt` | The whole conversion, step by step. Start here |
| `ColorBorders.kt` | Finds where the color changes sharply |
| `DrawnOutlines.kt` | Decides which drawn outlines become one line. The hardest part |
| `SolidAreas.kt` | Decides which dark areas stay solid black |
| `Thinning.kt` | Thins shapes to one-pixel lines |
| `LineGraph.kt` | Turns those pixels into strokes, without twigs and short leftovers. Ported from VectorCraft |
| `Curves.kt` | Turns strokes into smooth curves. Ported from VectorCraft |
| `Mask.kt`, `Layer.kt` | Helpers for working on pixels |

The main settings are constants at the top of these files. To check everything, run
`./gradlew assembleDebug test`. Pictures of every version compared are in
`.test-data/results/vectorcraft-comparison/index.html`, and of the solid area change in
`.test-data/results/solid-areas/index.html`, and of the short line change in
`.test-data/results/short-lines/index.html` and `short-lines-2/index.html`, and of the
weak border change in `weak-borders/index.html`. If Gradle finds no Java, set `JAVA_HOME` to a
JDK in `~/.jdks/`.

To see what a change did to the test images, run `scripts/compare-pages`. It converts them all, compares
them with the approved pages in `.test-data/approved/`, and prints a few numbers per changed image. Pictures go to
`.test-data/changes/`: `sheet-1.png` shows the biggest changed spots of each image, `overlay/` whole pages with new
lines green and lost lines red, `index.html` all of it at full size. Once the pages are good,
`scripts/compare-pages --approve` makes them the new approved ones. It can also compare two folders of pages.

It finds changes; it does not know which version is nicer. Spots are sorted by the amount of changed ink, so a big change
in the background can come before a small mouth. For one detail, look at that image's overlay.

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
and short lines, draw with an even pen, then add pupils and similar areas as solid black (see below).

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

This decision is our own, not VectorCraft's.

### Dark areas: solid or outlined

An area darker than 55 of 255 stays solid only if all of these hold. Any other keeps just its lines, so that it
can be colored. The numbers come from measuring every dark area in the fourteen test images.

- It is small: under 0.3% of the page.
- It is compact, not long or ragged.
- It is almost black: 40 or less on average. Most pupils measured 5 to 35, most shadows 40 to 54.
- At least 60% of its rim is a color border. Shadows fade out.
- At least 20% of its rim is near something light. Gaps in a dark background are not.

Parts narrower than about 8 px are cut off before judging and given back after. This splits a pupil from a dark
patch it touches, and brought back a fox pupil in `creature-cases-2`.

Compared by eye with the version before: the blobs in trees, ground shadows, clothes and dark backgrounds are
gone, and nearly all pupils stay. Lost: brown or grey noses no darker than a shadow (Zuma in `tlapky`,
the raccoon in `creature-cases-3`), and some eyebrows, which are now outlines. Left over: a few small dark
patches with sharp edges, such as under the fox's chin in `creature-cases-2` and between the legs in
`creature-cases-1`.

### Short lines: mouth or texture

Lines shorter than 50 px are removed as texture, but on a small face the whole mouth is shorter than that. Lines from
12 px now stay if their color change averages 35 or more (`STRONG_FROM` in `ColoringPage.kt`). Pieces of border
are dropped before that only under 6 px (`SHORTEST_BORDER`), it was 12.

**Small real details are welcome**, even many of them: specks on a stone, hair dashes, tiny flowers. Do not count
them as clutter.

The first version kept lines from 20 px with an average of 45. An estimate on the fourteen images: of about 2,600
short pieces, about 25% were that strong. By eye, the others are
mostly water, leaves and bark.

- **Better**: the faces of the small boy and girl in `dr2`, the fox's smile and nose in `creature-cases-3`, the paw
  badges in `tlapky`, specks on the stone in `puffin-rock-1`, Bandit's hair dashes in `bluey`.
- **Added by the lower limits**: Chase's freckles in `tlapky`, the hair dashes on Bluey's mum, the girl's second eye in
  `dr2`, the deer's nose in `creature-cases-3`.
- **Worse**: scattered bits in the leaves of `dr3`.
- **Tried, not used**: keeping short lines near a pupil. The pupils of the smallest faces are not found.
- Long but weak lines, such as the water in `dr2`, are handled in "Background clutter" below.

### Weak borders: a chin, a cheek, toes

A border used to need a strength of 30 somewhere and was cut wherever it fell below 15. That lost outlines between
nearly equal colors, such as the left lion's ear and chin in `lion-king-zazu`. Now a border of 80 px or more needs only
20, and any border is cut only below 10 (top of `ColorBorders.kt`).

The inside edge of a drawn outline is often such a weak border, which drew Peppa's neck and dress twice. So a weak border
that mostly follows a drawn outline is dropped (`usefulBorders` in `ColoringPage.kt`). Dropping weak borders near *any*
strong border was tried too, but it lost the chin and the toes again.

- **Better**: the lion's ear, chin and front leg, Peppa's cheek, the toes in `tlapky`.
- **Worse**: more lines in backgrounds, such as the ground in `lion-king-zazu`, the cave wall in `puffin-rock-2` and the
  water in `dr2`.

### Background clutter: weak lines in a crowd

A line from one fork or end to the next is removed if all of these hold (`removeCrowds` in `LineGraph.kt`):

- Its color change averages under 45 (`WEAK_BELOW` in `ColoringPage.kt`), and it is not a drawn outline.
- Such weak lines cover more than 5% of the 81 px square around it, on average along the line (`CROWDED_FROM`).
  A weak line that is alone stays, because it is more likely a chin or a fold.
- It is at most 160 px long. Longer ones are more often the edge of something, such as the wing in `dr2`.

To compare rules, the figures in all images were marked with rough boxes, and the removed length was measured inside and
outside them. The boxes also hold some background, so the real loss on figures is smaller than these numbers.
Average over the images:

| Rule | Lost on figures | Removed from background |
|---|---|---|
| Every line weaker than 20 | 4.6% | 9.4% |
| Weak lines in a crowd, over 5%, any length | 4.2% | 13.5% |
| The rule used | 3.5% | 12.3% |

- **Better**: the water in `dr2`, bark and trees in `dr`, `dr3` and `ernest`, stems in `puffin-rock-1`.
  `ernest` has 25% less ink, `dr2` 22%.
- **Unchanged**: `peppa`, `lion-king`, `tlapky`. `bluey` and both lions with Zazu hardly change.
- **Worse**: folds of the orange wing in `dr3`, the girl's scarf and strap in `dr`, some specks on the stone in
  `puffin-rock-1`, some flowers in `ernest`, some corn stalks in `creature-cases-3`.
- **Tried, not used**: a crowd limit of 4%. It removes more, but also feathers, a lion's cheek and grass blades.
- **Tried, not used**: how blurred a line is, how wiggly it is, and how strong its surroundings are. Alone or combined,
  none did better than the crowd. Keeping closed rings saved only a few specks.
- **Still busy**: backgrounds with strong lines, such as the plants in `bluey` and the grass in `creature-cases-1`.
  This rule cannot help there.

### Idea: detect 3D images and treat them differently

Tested on the fourteen images, seven drawn and seven 3D-animated. **Not worth it for now.**

- **Hard to detect**: the best signals were the share of the 16 most common colors, and the share of borders that belong
  to drawn outlines. Each puts 11 of 14 images on the right side, with a cutoff chosen on these same images, so new
  images would do worse. Painted cartoons (`ernest`, `puffin-rock-1`) measure like 3D, and `tlapky`, 3D on white,
  measures like a drawing.
- **Little to gain**: with the best clutter settings for each kind, about 3 to 4 percentage points more background would
  go at the same loss on figures. A wrong guess would cost some of that again.
- **What matters is how busy each part of an image is**, not how it was made. The crowd rule measures that at every
  line, so clean images stay as they are without a switch.

Drawn outlines work the same way already: they are found one by one, and an image without them simply has none. A separate
path could pay off for something that only 3D has, such as soft shading. If so, use a signal that changes gradually, not
a yes or no.

### VectorCraft compared with C

The original Rust program was run on nine images, with several color counts and line widths:

- **Color areas**: closed and smooth on flat cartoons (Peppa, the Puffin Rock birds), but drawn outlines
  become double lines. On shaded images the shading becomes false borders, and eyes get lost.
- **Center lines**: two or three lines for each drawn outline. Rubbing out the extra ones leaves dashes.
- **Line cleanup**: helps C, so only this part was ported. It works on the one-pixel lines, before they
  are drawn with the pen. It removes the shortest twigs first and joins the lines beside them, then fits
  curves that stay within about 1.5 px of the pixels.

Because lines are now curves with one even width, close parallel lines no longer clump into thick bars.
Merging of close forks was not ported. The license notice is in
`app/src/main/assets/licenses/VectorCraft-MIT.txt`, so it also ships inside the app.

### What did not work

- **Filling every narrow dark strip** (a black-hat filter on each channel) to catch colored
  outlines: it also filled every narrow dark area.
- **One global "merge lines closer than" setting**: 16 px closes Peppa's gaps, but turns detailed
  images into honeycomb. Even 6 px damages badges and small faces. The setting is gone.
- **Color areas only** (paint by numbers, tried on a photo of a frog): closed shapes, but ragged
  blobs on anything shaded.

### Open problems in C

1. Busy backgrounds are still the biggest weakness where their lines are strong. They need a "less detail" choice.
2. A few small dark patches are still solid, and some noses and eyebrows are not. See "Dark areas" above.
3. Small loops remain where outlines meet or end, such as both ends of Peppa's mouth.
4. Small gaps remain in images without drawn outlines, so some shapes are not closed.
5. Some mouths are still missing: the grey tiger's in `creature-cases-3` is too faint to count as a border, and
   Simba's in `lion-king` is still lost, even with the lower limits. Why is not known yet.
6. The softest color differences are still missed, and some soft outlines have gaps, such as the back of the left
   lion in `lion-king-zazu`.
7. The page is still 1400 px on its long side, and A4 at 300 dpi is 3508 px. The lines are curves now, so
   they can be drawn at any size, but solid areas are still pixels.

## Next step

1. Try it on a phone.
2. Draw the page at print size.
3. Add one "detail" slider. `WEAK_BELOW` and `CROWDED_FROM` are good candidates for it to change.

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

The project says it is a clean-room work, not based on Adobe's code; we
have not verified that.

Ruled out: [Informative Drawings](https://github.com/carolineec/informative-drawings) (a generative
model, see ADR 0001), [PiDiNet](https://github.com/hellozhuo/pidinet) (research use only), and
OpenCV (its Android package is about 120 MB before splitting by device, for a few filters we can
write ourselves).

## Test images

Put them in `.test-data/`, which git ignores. They show copyrighted characters and this repository
is public, so keep them, and conversions of them, out of commits, issues and screenshots.
