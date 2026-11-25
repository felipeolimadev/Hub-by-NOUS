package com.nous.hub.data.weather

import java.text.Normalizer
import java.util.Locale

/**
 * Place-label resolution and sanitising (`weather-place-label-rev4.md` §3.1–§3.2,
 * narrowed to two roles by `weather-place-label-rev5.md` §3.1).
 *
 * Pure by design: no Android imports, no network, one pass. The sanitised value is
 * what gets persisted and rendered, so there is exactly one clean string and no
 * second repair path.
 */
private const val MAX_PLACE_CODE_POINTS = 64

/** Values that name nothing, even though they are strings (`rev4` §3.2.5). */
private val PLACEHOLDER_NAMES = setOf("null", "n/a", "na", "unknown", "undefined", "-", "—", ".")

/**
 * Role selection: **city → locality only**.
 *
 * Any regional or nested sub-locality field the endpoint may return is an
 * **unverified** name and is not read at all — a guessed field name is what rev 4
 * §2 forbade. A country is never a place, so nothing below locality is considered.
 *
 * One role, one name: the first role that survives [resolvePlaceLabel] wins and is
 * returned verbatim. Roles are never concatenated, abbreviated or joined by a
 * preposition.
 */
fun resolvePlaceLabel(city: String?, locality: String?): String? =
  resolvePlaceLabel(city) ?: resolvePlaceLabel(locality)

/**
 * The sanitiser (`rev4` §3.2), applied **once** when the snapshot is built:
 *
 *  1. `null` / blank → `null`;
 *  2. NFC;
 *  3. strip C0/C1 controls, `U+200B–U+200D`, `U+FEFF`, and bidi overrides/isolates
 *     `U+202A–U+202E`, `U+2066–U+2069`;
 *  4. collapse every whitespace run (`\s`, `U+00A0`, `U+2007`, `U+202F`, `U+3000`)
 *     to one `U+0020`, then trim;
 *  5. reject empty, letterless, longer than 64 code points, or a known placeholder;
 *  6. otherwise return the string **verbatim** — no case folding, no translation,
 *     no transliteration, no ASCII folding.
 */
fun resolvePlaceLabel(raw: String?): String? {
  if (raw.isNullOrBlank()) return null

  val normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
  val stripped = buildString(normalized.length) {
    for (character in normalized) {
      if (!character.isPlaceControl()) append(character)
    }
  }
  val collapsed = collapseWhitespaceRuns(stripped).trim()

  if (collapsed.isEmpty()) return null
  if (collapsed.none { it.isLetter() }) return null
  if (collapsed.codePointCount(0, collapsed.length) > MAX_PLACE_CODE_POINTS) return null
  if (collapsed.lowercase(Locale.ROOT) in PLACEHOLDER_NAMES) return null

  return collapsed
}

/** C0/C1 controls, zero-width characters and bidi controls are never part of a name. */
private fun Char.isPlaceControl(): Boolean =
  isISOControl() ||
    this in '\u200B'..'\u200D' ||
    this == '\uFEFF' ||
    this in '\u202A'..'\u202E' ||
    this in '\u2066'..'\u2069'

/** Space plus the non-breaking/typographic spaces the spec lists explicitly. */
private fun Char.isPlaceSpace(): Boolean =
  this == ' ' ||
    this == '\u00A0' ||
    this == '\u2007' ||
    this == '\u202F' ||
    this == '\u3000'

private fun collapseWhitespaceRuns(value: String): String {
  val out = StringBuilder(value.length)
  var previousWasSpace = false
  for (character in value) {
    if (character.isPlaceSpace()) {
      if (!previousWasSpace) out.append(' ')
      previousWasSpace = true
    } else {
      out.append(character)
      previousWasSpace = false
    }
  }
  return out.toString()
}
