# Guided channel creation

Phase 6.4 (#24) uses the Channels destination, the current local configuration
and the same memory rules as the manual editor. These interaction contracts
can inform #38. The assistant uses only the existing Region 2 shift heuristic.

## Entry and navigation

- **Add channel** opens the manual editor. **Guided channel** starts with the
  first free memory position and the model defaults. Both require a loaded
  configuration, an idle operation and free space.
- Keep the form local to the assistant. Preserve raw text, including unfinished
  decimals, across steps. Back moves from Review to Access to Frequency. Back
  on Frequency and Cancel on any step close the assistant. The previous list,
  filters, draft and settings stay intact.
- Frequency takes the handset RX frequency. A suggestion can be reapplied
  explicitly. Editing the offset or direction disables automatic updates.
  Simplex stores zero offset. Show RX and TX from the same integer-Hz channel
  used for validation, using the current locale for presentation.
- Access offers no tone, TX CTCSS, matching TX/RX CTCSS (TSQL) and matching
  DTCS codes with polarity. Use the loaded model's lists. Keep advanced
  options available and leave split TX, TX off and cross modes in the manual
  editor.
- Location is optional. A handset Maidenhead locator belongs to the device.
  Include a copy in the CSV comment only on explicit opt-in. The operator
  can complete the flow offline, with GPS disabled or permission denied.

## Review and confirmation

Show the computed frequencies, shift, access, mode, power, step, scan flag,
CSV comment, memory position and display name. Check the current configuration
with `ChannelEditorRules.analyze` and a null original position. Validate the
position against the actual range and occupied slots. Only **Add to draft**
submits the proposed channel through the existing save callback. Revalidate
against the latest configuration at save time.

A rejected edit leaves the form available. An accepted edit returns to the
channel list with a local draft. The existing recovery warning handles a
private journal failure. Saving a local image and confirming a radio write
remain separate actions. Settings use the same draft lifecycle and the fields
decoded by the selected driver. The operator profile has its own local storage.

## Regression checks

Exercise both radio families, full memory, an occupied position, names at
the model limit, a manual shift followed by a frequency edit, simplex,
CTCSS, DTCS, back, cancellation with an existing draft, and confirmation.
Verify the rendered review against the resulting list. Check permission
denial and optional CSV inclusion separately. Verify the squelch range,
beep and the UV-5R backlight choices. Record device observations using the
[Android UI validation protocol](android-ui-validation.md).
