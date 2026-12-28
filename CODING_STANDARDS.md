# Coding standards

For reviewing a change, and for writing Kotlin code or its docs.

## Organizing code

- **Small public surface:** a module publishes an interface and a factory that creates the implementation. Everything
  else is `internal`. `ColoringPageConverter` and `ColoringPageConverterFactory` are the example.
- **Packages:** `internal` reaches the whole module, so packages show what belongs together: the implementation in one,
  and general tools that it uses in another.
- **Files:** a file is named after the class in it. A second class stays in the file only if it is `private`, or makes no
  sense without the first, as `BlobFinder` and `Blob`. A reader who sees an import should know which file to open.
- **Functions outside a class:** fine as `private` helpers beside their only user, as extensions of a class of the module,
  and as one step of an algorithm in the file named after its result (`inkOf` in `Ink.kt`). A module's public face is a
  class.
- **Constants:** those that are tuned together are in one `object`, and used with its name: `SpotLimits.LARGE`. Constants
  of one file are `private` at its top.

## Documenting code

Start the doc of an entry point with what it does for its caller, in words from `GLOSSARY.md`. Then the result, then the
idea behind it. Explain each idea before relying on it. Write for someone who opens this file first. Helpers and constants
can stay at one line.

Check each new, changed or moved doc in two ways:

- **Clear:** a Java developer who knows neither the algorithm nor image processing understands each sentence the first
  time. Every "this" and "it" has one possible meaning, and every reason is written out.
- **True:** compare it with the code: conditions, units, what a constant is compared with, and which steps run first.

These were rejected:

| Doc | Problem | Better |
|---|---|---|
| Makes coloring pages like a pencil filter | What is a pencil filter? | Turns an image into a coloring page in the way photo apps make a photo look like a pencil drawing. |
| Two spots that just miss this are sure as well if they are nearly the same, because chance seldom makes such a pair. | "This" is unclear, and the reason is only hinted at. | If there is a second one beside it that looks almost the same, both count as sure: two shadows rarely look that alike, but the two eyes of a face do. |
