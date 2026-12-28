# Working on the conversion

The conversion turns an image into a coloring page. It is the module `coloringpage`: plain Kotlin, which must not use
Android.

- `PencilFilterConverter` in the package `pencilfilter` is the implementation. Start there.
- The package `raster` has general tools for pixels.
- The app reaches the conversion through `toColoringPage`. `ColoringPageTest` in the app tests both together, because it
  draws its images with Android's classes. Tests that need no Android are in the module: `./gradlew :coloringpage:test`.

## Checking a change

After changing what the conversion does, run `scripts/compare-pages` instead of viewing whole pages: images are what fills
the context. A change that only reshapes code (splitting a line, renaming, moving a function) does not need it; reordering
steps or touching arithmetic does.

1. Read the printed report. Nothing changed: done. The numbers and the sheets only count lines, so pages where only
   something paler changed are listed by name: judge those in `.test-data/changes/index.html`. To compare
   two rules, use its `average` line: a good rule takes much from the background and little from the figures. Boxes for
   new test images go in `.test-data/figures.txt`.
2. View `.test-data/changes/sheet-1.png` only. For one detail, view that image's file in `.test-data/changes/overlay/`.
3. Many spots, or before approving: give the sheets to the `page-change-reviewer` agent, then view only what it calls worse or unclear.
4. The user judges the full pages in `.test-data/changes/index.html`. Run `scripts/compare-pages --approve` only when they say so.

Do not build other comparison pictures. To study a large outside codebase, use a subagent that returns a summary.
