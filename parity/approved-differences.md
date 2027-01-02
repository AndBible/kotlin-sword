# Approved parity differences

Intentional differences between the KSword baseline (oracle) and the current code. Each entry: parity
test and case, the difference, the reason, the approving review. Anything not listed here fails
`parityTest`.

## Search (K6, `SearchCorpusParityTest`)

`SearchCorpusParityTest` compares, for every corpus module and every query of `SearchQuerySets.kt`, the verse
set (or the failure kind) of the baseline Lucene 3.6.2 search with the FTS5 search. An entry here is either a
rule (`RULE <id>`, recognized by `approvedRule` in the test, which states the exact shape of both outcomes) or one
case (`DIFF <Module> <query as a JSON string>`, a difference of that single query). Approved differences are
printed (`K6 APPROVED ...`) and pass; nothing else may differ. File format (read by the test): a `DIFF <Module> "<query as a JSON string>"` entry must start the line (no bullet, no
indent); `RULE <id>` entries are substring-matched, so keep the `RULE <id>:` wording. Rules are recognized by the
parser's reported syntax (`UnsupportedSearchSyntaxException.syntax`) or the failure kinds, not by query text. Bracket
input that is not a complete `[a TO b]` range is a parse error in both implementations and needs no entry. The test
caches indexes in `kotlin-sword/build/k6-indexes` (keyed by module hash and index-shaping classes); run
`rm -rf kotlin-sword/build/k6-indexes` before a gate run. Searches that the UI sends (all / any / phrase,
trailing `*`, `strong:`, the `+[range]` suffix) have no entry here; any such difference is a defect or goes to the
user first (spec 6.3).

### Rules

- RULE K6-3-unsupported-syntax: `field:x` for any field other than `strong:` (`heading:x`, `note:x`, `a:b`), `^` boosts
  (`a^2`, `(a b)^2`, `"a b"^3`) and Lucene term ranges (`{a TO b}`, `[a TO b]` when not taken by the JSword range
  layer). Baseline: accepts and returns results (or fails in Lucene's parser). Here: `UnsupportedSearchSyntaxException`.
  Reason: decision K6-3 (the dropped Lucene syntax fails with a typed, user-visible error, never a silent wrong
  result; no UI or docs path uses these forms). Approved: spec K6-3 (user decision, 2026-10-16).
- RULE strong-phrase-or-fuzzy: `strong:"a b c"` (a quoted multi-number phrase) and `strong:term~` (fuzzy on the
  Strong's field). Baseline: accepts. Here: `UnsupportedSearchSyntaxException`. Reason: the Strong's field is an
  exact-number field in the new index; a phrase over several numbers and a fuzzy Strong's number have no UI or docs
  path (the "find all" link of a Strong's number sends `strong:<number>`). Approved: Task 12/14 review; follows spec K6-3; no ordinary UI search affected.
- RULE fuzzy-similarity-at-least-1: `term~1` and `term~1.0` (a similarity of exactly 1). Baseline: Lucene's `FuzzyQuery`
  throws a raw `IllegalArgumentException` (minimumSimilarity >= 1) from the parser. Here: the usual typed
  `BookException` ("Search failed.", cause `QueryParseException`). Reason: both fail, the baseline with an untyped
  exception that escapes JSword's `BookException` contract; review focus 5 requires a typed failure. The user
  sees the same "search failed" either way. `term~2` and `term~1.5` (similarity above 1) are not a difference: the
  baseline already rejects them with a `ParseException`, and the port mirrors that (`LuceneSyntaxParser`, fuzzy
  similarity check). Approved: Task 11/14 review; no ordinary UI search affected.
- RULE nesting-over-200: parenthesis nesting deeper than 200 levels. Baseline: works down to about 2,000 levels
  and overflows its stack at about 3,000. Here: a typed `BookException` (cause `QueryParseException`) above 200
  levels, so a pasted pathological query cannot overflow the stack on any platform (the iOS stack is smaller). Approved: Task 11/14 review; no ordinary UI search affected.
  Reason: robustness; no real query nests beyond a handful of levels.
- RULE strongs-wildcard-case: `strong:H72*`, `strong:G*`, `strong:h*` (a wildcard or prefix on the Strong's field).
  Baseline: the parser lowercases the pattern while the indexed Strong's tokens are uppercase, so it returns 0
  verses. Here: the pattern is uppercased and matches the tokens case-insensitively. Reason: the baseline result is
  an evident defect, not a behavior to keep. Approved: user, 2026-10-17 ("cheap, so do it").

### Approximations (no difference observed)

- An unquoted `strong:` term that analyzes to several tokens is evaluated by intersecting the result sets of its
  tokens (`FtsQueryEvaluator`), an approximation of the baseline's phrase-like handling. No difference was observed on
  the matrix.

### Reproduced baseline quirks (not differences)


### Known differences outside the query matrix (documented, not exercised by it)

- Ranked search (`SearchModifier.isRanked == true`): baseline ranks by Lucene score; here `UnsupportedSearchSyntaxException("ranked")`.
  Reason: K6-3; no UI path sets it.
- General books and genbook / tree-keyed books are indexed non-recursively. The baseline's recursive tree walk
  overflowed the stack on real modules; searching them still fails like the baseline (`VerseCollector` cannot
  collect a non-verse key; review focus 3).
- Thai word breaking: Android and the desktop JVM keep the platform word breaker (`java.text.BreakIterator` for `th`:
  ICU data on Android, JDK data on the JVM, as the baseline did), iOS ships the ported OpenJDK 17 dictionary data
  (`ThaiBreakPort`, compiled into iOS binaries only). The JVM build equals the baseline on the corpus (`ThaiPortVsJdkTest`, the ThaiKJV matrix);
  Android versus iOS may break rare words differently. Platform note (spec: Thai, builder call), not a code defect.

### Outside the matrix

- Turkish and Azerbaijani device locales: the baseline lowercases wildcard and prefix terms with
  `String.toLowerCase()` in the default locale, so a dotless-i mismatch makes `ISA*` match nothing on tr/az devices.
  K6 lowercases locale-invariantly and finds results (an improvement). The matrix runs in en_US and cannot see it.
  Approved by controller ruling.

### Cases

_None yet._

## Versification mappings (`CorpusParityTest`)

The baseline carries JSword's mapping tables with their errors. The verses below are corrected (AndBible/and-bible#4471,
AndBible/and-bible#4449). `CorpusParityTest` compares every verse of every versification with a table and accepts exactly these:
`V11N <versification> <verse>: <baseline KJV verses> -> <current>` at the start of a line (`(none)`: no verse). A passage of
the reference corpus may differ only when it holds one of them. Approved: user, 2027-01-01 (the design's table, all rows).

- Catholic, Catholic2, Hos 12:2-15: the rule pointed at Hos 1, which has only 11 verses. Same correction as
  [crosswire/jsword#161](https://github.com/crosswire/jsword/pull/161).
- Synodal, SynodalProt, Ps 12:6: the rule's range ran backwards (`Ps.13.5-Ps.12.6`). Same correction as
  [crosswire/jsword#161](https://github.com/crosswire/jsword/pull/161).
- Synodal, SynodalProt, German, Luther, 2 Cor 13:12: it holds KJV 13:12 and 13:13.
- German, Luther, Ps 51, 52, 54, 60: the title fills two verses. 1 Sam 21:15: a stray rule added KJV 21:15.
- Leningrad, MT, Neh 7:68: the codex lacks KJV 7:68.
- Segond, Ps 22:1-2, 54:2, 68:2, 69:2, Isa 64:1: wrong psalm or verse number. Mark 11:0: a rule for the verse 10:53, which this
  versification does not have (named in [crosswire/jsword#161](https://github.com/crosswire/jsword/pull/161)), landed on it.
- Vulg, Ps 3:9, 4:1-8 and 98: no rules. Ps 28:1: KJV 29:1 was missing from its range.
- Synodal, SynodalProt, 1 Kgs 18:34 (AndBible/and-bible#4483): the rule `1Kgs.18.33!b-1Kgs.18.34` was a range that begins with a
  part of a verse, which the mapper does not support. Every conversion but the one to KJVA threw (`!` is the type of the
  exception). It is two rules now, as in Leningrad and MT. The KJVA verses are 18:33-34 as before.
- Catholic, Catholic2, Vulg, 2 Cor 13:12-13: no rules, so nothing reached KJV 13:14. 13:12 holds KJV 13:12 and 13:13. Read in the
  Clementine Vulgate, the Douay-Rheims and Crampon 1923. Approved: user, 2027-01-02.

V11N Catholic 2Cor.13.12: 2Cor.13.12 -> 2Cor.13.12-2Cor.13.13
V11N Catholic 2Cor.13.13: 2Cor.13.13 -> 2Cor.13.14
V11N Catholic2 2Cor.13.12: 2Cor.13.12 -> 2Cor.13.12-2Cor.13.13
V11N Catholic2 2Cor.13.13: 2Cor.13.13 -> 2Cor.13.14
V11N Vulg 2Cor.13.12: 2Cor.13.12 -> 2Cor.13.12-2Cor.13.13
V11N Vulg 2Cor.13.13: 2Cor.13.13 -> 2Cor.13.14
V11N Catholic Hos.12.2: Hos.1.1 -> Hos.12.1
V11N Catholic Hos.12.3: Hos.1.2 -> Hos.12.2
V11N Catholic Hos.12.4: Hos.1.3 -> Hos.12.3
V11N Catholic Hos.12.5: Hos.1.4 -> Hos.12.4
V11N Catholic Hos.12.6: Hos.1.5 -> Hos.12.5
V11N Catholic Hos.12.7: Hos.1.6 -> Hos.12.6
V11N Catholic Hos.12.8: Hos.1.7 -> Hos.12.7
V11N Catholic Hos.12.9: Hos.1.8 -> Hos.12.8
V11N Catholic Hos.12.10: Hos.1.9 -> Hos.12.9
V11N Catholic Hos.12.11: Hos.1.10 -> Hos.12.10
V11N Catholic Hos.12.12: Hos.1.11 -> Hos.12.11
V11N Catholic Hos.12.13: Hos.2.0 -> Hos.12.12
V11N Catholic Hos.12.14: Hos.2.1 -> Hos.12.13
V11N Catholic Hos.12.15: Hos.2.2 -> Hos.12.14
V11N Catholic2 Hos.12.2: Hos.1.1 -> Hos.12.1
V11N Catholic2 Hos.12.3: Hos.1.2 -> Hos.12.2
V11N Catholic2 Hos.12.4: Hos.1.3 -> Hos.12.3
V11N Catholic2 Hos.12.5: Hos.1.4 -> Hos.12.4
V11N Catholic2 Hos.12.6: Hos.1.5 -> Hos.12.5
V11N Catholic2 Hos.12.7: Hos.1.6 -> Hos.12.6
V11N Catholic2 Hos.12.8: Hos.1.7 -> Hos.12.7
V11N Catholic2 Hos.12.9: Hos.1.8 -> Hos.12.8
V11N Catholic2 Hos.12.10: Hos.1.9 -> Hos.12.9
V11N Catholic2 Hos.12.11: Hos.1.10 -> Hos.12.10
V11N Catholic2 Hos.12.12: Hos.1.11 -> Hos.12.11
V11N Catholic2 Hos.12.13: Hos.2.0 -> Hos.12.12
V11N Catholic2 Hos.12.14: Hos.2.1 -> Hos.12.13
V11N Catholic2 Hos.12.15: Hos.2.2 -> Hos.12.14
V11N German 1Sam.21.15: 1Sam.21.14-1Sam.21.15 -> 1Sam.21.14
V11N German 2Cor.13.12: 2Cor.13.13 -> 2Cor.13.12-2Cor.13.13
V11N German Ps.51.2: Ps.51.1 -> Ps.51.0
V11N German Ps.52.2: Ps.52.1 -> Ps.52.0
V11N German Ps.54.2: Ps.54.1 -> Ps.54.0
V11N German Ps.60.2: Ps.60.1 -> Ps.60.0
V11N Leningrad Neh.7.68: Neh.7.68-Neh.7.69 -> Neh.7.69
V11N Luther 1Sam.21.15: 1Sam.21.14-1Sam.21.15 -> 1Sam.21.14
V11N Luther 2Cor.13.12: 2Cor.13.13 -> 2Cor.13.12-2Cor.13.13
V11N Luther Ps.51.2: Ps.51.1 -> Ps.51.0
V11N Luther Ps.52.2: Ps.52.1 -> Ps.52.0
V11N Luther Ps.54.2: Ps.54.1 -> Ps.54.0
V11N Luther Ps.60.2: Ps.60.1 -> Ps.60.0
V11N MT Neh.7.68: Neh.7.68-Neh.7.69 -> Neh.7.69
V11N Segond Isa.64.1: Isa.64.1 -> Isa.64.2
V11N Segond Mark.11.0: Mark.10.52 -> Mark.11.0
V11N Segond Ps.22.1: Ps.21.1 -> Ps.22.1
V11N Segond Ps.22.2: Ps.21.1 -> Ps.22.1
V11N Segond Ps.54.2: Ps.54.2 -> Ps.54.1
V11N Segond Ps.68.2: Ps.68.2 -> Ps.68.1
V11N Segond Ps.69.2: Ps.69.2 -> Ps.69.1
V11N Synodal 1Kgs.18.34: !java.lang.ClassCastException -> 1Kgs.18.33-1Kgs.18.34
V11N Synodal 2Cor.13.12: 2Cor.13.13 -> 2Cor.13.12-2Cor.13.13
V11N Synodal Ps.12.6: Ps.12.6-Ps.13.5 -> Ps.13.5-Ps.13.6
V11N SynodalProt 1Kgs.18.34: !java.lang.ClassCastException -> 1Kgs.18.33-1Kgs.18.34
V11N SynodalProt 2Cor.13.12: 2Cor.13.13 -> 2Cor.13.12-2Cor.13.13
V11N SynodalProt Ps.12.6: Ps.12.6-Ps.13.5 -> Ps.13.5-Ps.13.6
V11N Vulg Ps.3.9: (none) -> Ps.3.8
V11N Vulg Ps.4.1: Ps.4.1 -> Ps.4.0
V11N Vulg Ps.4.2: Ps.4.2 -> Ps.4.1
V11N Vulg Ps.4.3: Ps.4.3 -> Ps.4.2
V11N Vulg Ps.4.4: Ps.4.4 -> Ps.4.3
V11N Vulg Ps.4.5: Ps.4.5 -> Ps.4.4
V11N Vulg Ps.4.6: Ps.4.6 -> Ps.4.5
V11N Vulg Ps.4.7: Ps.4.7 -> Ps.4.6
V11N Vulg Ps.4.8: Ps.4.8 -> Ps.4.7
V11N Vulg Ps.28.1: Ps.29.0 -> Ps.29.0-Ps.29.1
V11N Vulg Ps.98.1: Ps.98.1 -> Ps.99.1
V11N Vulg Ps.98.2: Ps.98.2 -> Ps.99.2
V11N Vulg Ps.98.3: Ps.98.3 -> Ps.99.3
V11N Vulg Ps.98.4: Ps.98.4 -> Ps.99.4
V11N Vulg Ps.98.5: Ps.98.5 -> Ps.99.5
V11N Vulg Ps.98.6: Ps.98.6 -> Ps.99.6
V11N Vulg Ps.98.7: Ps.98.7 -> Ps.99.7
V11N Vulg Ps.98.8: Ps.98.8 -> Ps.99.8
V11N Vulg Ps.98.9: Ps.98.9 -> Ps.99.9
