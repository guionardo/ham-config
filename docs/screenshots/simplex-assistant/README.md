# Guided simplex assistant in the contextual channel editor (#38)

The application revision tested on 2027-01-01 was
`4ca106972213c35f654e16af69dae32ebb3e4717` on
`feat/38-simplex-assistant`, which includes the merged `origin/main` changes
from #25 (`a67bba5`). The debug APK and unit tests matched this commit. The
working tree contained only refreshed screenshot evidence from the capture
pass; the evidence was committed after visual review.

## Environment and verification

- Android emulator `emulator-5564` (AVD `ham24`), Android SDK built for x86,
  Android 8.0.0 / API 26. Ham Config 0.1.0 debug, version code 1, package
  `org.hamconfig`.
- Compact captures used 1080 × 1920 native pixels at 420 dpi (411 dp wide).
  Wide captures used 1920 × 1080 native pixels at the 240 dpi debug override
  (1280 × 720 dp landscape). The system locale was `en-US` or `pt-BR`; the
  simulator's `dark` flag selected the dark palette.
- `./scripts/verify.sh` passed with 318 JVM tests in each of debug and release,
  zero failures, zero errors and zero skips. Both APKs built and release lint
  passed. `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`
  passed (9 tests).
- The release APK was inspected and does not contain `TEST.X`, `TEST.SRC`,
  `SimplexDebugFixture` or the embedded synthetic fixture payload. Synthetic
  positive candidates exist only in debug simulation and are labelled
  `TEST FIXTURE` / `FIXTURE DE TESTE` in the UI.
- `scripts/capture-ui.sh` checked focus, title and contextual labels in stable
  UIAutomator hierarchies before and after each capture. Each original PNG was
  inspected at native resolution for the active step, controls, theme, layout,
  clipping and legibility before publication.
- Installed `app/build/outputs/apk/debug/app-debug.apk` built by
  `verify.sh` on the tested commit. Used debug simulation scenarios
  `simplex-assistant-entry`, `simplex-assistant-unavailable`,
  `simplex-assistant`, `simplex-assistant-full` and
  `simplex-assistant-conversion`. The radio data, operator context and radio
  capabilities were synthetic. No physical radio, backup or draft storage was
  accessed.

## Capture matrix

| Layout and locale | Observed state | Evidence | Validation | Result |
| --- | --- | --- | --- | --- |
| Compact light, en | Channels list with Simplex assistant entry | [Entry](compact-light-simplex-entry-en.png) | Hierarchy + visual | Pass |
| Compact light, en | 146.520 MHz evaluated with unavailable/unqualified policy and reasons | [Unavailable](compact-light-simplex-unavailable-en.png) | Hierarchy + visual | Pass |
| Compact dark, en | Explicit review for 0.0011 MHz; RX/TX before → after; Use frequency (does not save) | [Review](compact-dark-simplex-review-en.png) | Hierarchy + visual | Pass |
| Wide light, en | 5 eligible candidates, continuable page, Load more | [Candidates](wide-light-simplex-candidates-en.png) | Hierarchy + visual | Pass |
| Wide dark, en | Channel memory full warning; read-only inspection still available | [Memory full](wide-dark-simplex-memory-full-en.png) | Hierarchy + visual | Pass |
| Compact light, pt-BR | 146,520 MHz evaluated with unavailable/unqualified policy and reasons | [Indisponível](compact-light-simplex-unavailable-pt-br.png) | Hierarchy + visual | Pass |
| Compact dark, pt-BR | Explicit review for 0,0011 MHz with decimal comma and no-save action | [Revisão](compact-dark-simplex-review-pt-br.png) | Hierarchy + visual | Pass |
| Wide light, pt-BR | 5 eligible candidates in localized pt-BR copy | [Candidatos](wide-light-simplex-candidates-pt-br.png) | Hierarchy + visual | Pass |
| Wide dark, pt-BR | Non-simplex target explains duplex offset/RX/TX and requires explicit conversion opt-in | [Conversão](wide-dark-simplex-conversion-pt-br.png) | Hierarchy + visual | Pass |

All rows passed both hierarchy checks and visual review. Every compact and wide
screen was sampled in light and dark, with both English and pt-BR represented in
the matrix.

## Behavioral checks

- Entered `146.520` (en) and `146,520` (pt-BR) manually and confirmed the raw
  value was preserved and the unavailable result offered no candidate action.
- Searched `0.0011`–`0.0016` MHz (en) and `0,0011`–`0,0016` MHz (pt-BR) with
  the technical step. The partial/continuable page returned five eligible
  candidates; selecting `0.0011 MHz` opened the explicit preview showing
  before/after RX, TX, mode and free position.
- Confirmed the preview action `Use frequency (does not save)` opens the
  existing contextual editor for a new channel at the free position and does
  not persist anything by itself. Manual editing, the existing channel header
  assistant entry and the explicit save path remain available.
- Confirmed the non-simplex target screen explains the current duplex, RX and
  TX and requires an explicit conversion toggle; no silent TX reinterpretation
  occurs.
- Confirmed the full-memory target keeps inspection available while creating a
  new channel is blocked.
- Confirmed the edit dialog keeps its fixed header below the status bar while
  the IME is open on API 26 after setting the dialog soft-input mode to resize.
- A runtime crash on API 26 (`java.math.BigInteger.longValueExact()` in
  `SimplexEngine.gridPoint`) was found during device qualification and fixed in
  `9c055e7`; search and candidate review then completed on API 26 in the
  tested merged revision.

## Limits and restoration

- Positive candidates came only from the debug-only synthetic TEST.X fixture
  with synthetic radio capabilities and operator context. Production has no
  qualified dataset and fails closed with unavailable/unqualified status; the
  unavailable captures show that fail-closed state with the debug test badge.
- No physical radio writes, transmissions, backups, draft journal changes or
  CSV operations were performed during capture. No actual TalkBack spoken
  session was run; accessibility labels, live regions, headings and focus were
  checked through semantics/UIAutomator hierarchy and visual review only.
- Wide two-column layout was qualified at 1280 × 720 dp landscape. A separate
  physical tablet profile was not available.
- Restored the emulator to `en-US`, portrait, `wm density reset` (420 dpi),
  automatic rotation enabled and rotation 0, and stopped it. Restored the
  connected phone (`192.168.1.12:37007`) to automatic rotation enabled,
  rotation 0 and removed the temporary notification-icon setting; left its
  system theme unchanged.
