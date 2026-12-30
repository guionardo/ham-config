# Supported hardware and limitations

Ham Config is a configuration-only Android app. It requires a physical Android
device with USB Host/OTG support (API 26 or newer) and a compatible USB
programming cable. It does not provide voice, audio, PTT, live control, or
digital-radio features.

## Supported radio models

| Radio family | Selection in app | Validated firmware / fingerprint | Image | Notes |
|---|---|---|---|---|
| Baofeng UV-5R, UV-5RA, UV-S9 | **Baofeng UV-5R** | `HN5RV011`, base type `N5RV`, ident `AA 30 76 04 00 05 20 DD` | 6472 bytes (`0x1948`) | Chosen by CHIRP as a UV-5R family radio. The UV-S9 handshake includes CHIRP's A58 magic candidate for BF-F8HP-style variants. |
| Retevis RT-85 | **Retevis RT-85** | `UV88` handshake fingerprint | 8864 bytes (`0x22A0`) | Uses the RT-85/TYT UV88 clone protocol at 57,600 baud. Protected range `0x1680-0x193F` is not written. |

Validated physical tests are tracked in GitHub issues #8 (UV-5RA read), #9
(UV-5RA write), #12 (RT-85 read/write), and #13 (UV-S9 read/write). The tests
used a Redmi Note 9S (Android 12) and a CH340 cable.

### Model and firmware rules

- **UV-5R family:** The read probe tries the UV-5R clone magics used by CHIRP,
  including `50 BB FF 20 14 04 13` for BF-F8HP-style UV-S9 units. The driver
  validates the firmware base type before downloading the image. Classic
  original firmware (`BFB` versions below 291) uses the limited auxiliary write
  ranges. Unknown or unsupported base types are rejected before a backup is
  saved.
- **UV-82X3 classification:** Firmware classification gives explicit
  precedence to the validated `HN5RV011` UV-5R-family marker. The exact
  `HN5RV01` marker is reported as Baofeng/Radioddity UV-82X3 and rejected, and
  other `HN5RV01`-prefixed strings (for example `HN5RV012`) are rejected as
  ambiguous instead of silently matching the shorter `N5RV` marker. Do not
  assume a UV-82X3 is compatible with this build.
- **RT-85:** Only the `UV88` fingerprint is accepted. Other UV88-protocol
  fingerprints are explicitly rejected: `UV99` (Retevis RA89), `UV78`
  (Explorer QRZ-1), `UV29` (Retevis P2), and `UV98` (TYT TH-98). TYT TH-UV88
  shares the protocol and image layout but has not been separately validated.
- **RT-85 reserved mode bit:** The physical RT-85 sets reserved work-mode bit
  `0x20` at image offset `0x1140` when leaving write mode. Read-back
  verification tolerates only that observed bit; all other differences fail
  verification.
- **Image compatibility:** Image backups are model-specific. A UV-5R-family
  backup cannot be written to an RT-85 and vice versa. Writes also verify the
  connected radio's identity/firmware/auxiliary check data before sending
  blocks.
- **Unsupported/untested variants:** Other Baofeng UV-5R-family variants
  (for example BF-F8HP-specific base markers, UV-82, UV-6, or other CHIRP base
  types) and other radios are not guaranteed to read or write. Collect a
  read-only capture and add deterministic fixtures before adding support.

## USB programmer cables

The app includes `usb-serial-for-android` and declares USB filters for common
programming cables:

| Cable / chipset | USB VID:PID in filter | Driver | Hardware status |
|---|---|---|---|
| CH340 / CH341 | `1a86:7523` | CH34x | **Validated** for loopback, radio read, and radio write on Android 12 with UV-5RA, UV-S9, and RT-85 radios |
| FTDI FT232R | `0403:6001` | FTDI | Enumerated/supported by library; physical radio validation pending (#7) |
| Silicon Labs CP210x | `10c4:ea60` | CP210x | Enumerated/supported by library; physical radio validation pending (#7) |
| Prolific PL2303 | `067b:2303` | PL2303 | Enumerated/supported by library; physical radio validation pending (#7) |
| Generic CDC ACM | class `02` / subclass `02` / protocol `01` | CDC ACM | Enumerated/supported by library; physical radio validation pending (#7) |

Other VID/PID variants may appear in **USB devices** but are not covered by
the automatic attach filter or have not been validated. USB permission is
granted per device; if access is denied, tap **Grant USB permission** again.

### Connection steps

1. Use a phone/tablet with USB Host/OTG support and a suitable OTG adapter.
2. Install the APK. The app has no network permission and works offline after
   installation.
3. Connect the programming cable to the Android device through OTG.
4. Open **USB Diagnostics**, grant USB permission when prompted, select the
   cable, and check that the driver, ports, and permission are shown.
5. Optional cable check: disconnect the radio, short the cable plug's TX and
   RX pins, run **Loopback test**, then remove the jumper. Do not run loopback
   with a radio connected.
6. Connect the radio, switch it on, select a normal working channel, and set
   the volume to a reasonable listening level. Avoid transmit/receive activity
   during programming.
7. Select the matching radio family (**Baofeng UV-5R** for UV-5R/UV-5RA/UV-S9,
   or **Retevis RT-85**) and tap **Read radio and save backup**.
8. Confirm the saved backup and checksum before editing or writing.
9. In **Configuration editor**, edit channels/settings or import/export CHIRP
   CSV. Use **Apply changes** to validate and save a new backup image, or
   **Discard changes** to revert the editor.
10. To restore, load a saved backup from **Saved backups**, then write it.
11. To write, tap **Write backup to radio…**, read the warning, confirm, and
    keep the radio connected until read-back verification finishes. A failed
    write is reported as a failure; restore the known-good backup before
    relying on the radio.

## Known limitations and safety notes

- Always keep a known-good backup before writing. A cable disconnect, radio
  power loss, or low battery during a write can leave a radio partially
  programmed.
- If a write stops partway through or verification fails, do not retry blindly.
  Preserve the error details and restore the known-good backup first.
- UV-5R-family and RT-85 image layouts are firmware-specific. Firmware
  revisions may change auxiliary data, tones, or protected ranges; use a fresh
  read from the same radio before writing.
- CSV comments are portable editor/CSV data; the supported radio images do not
  store per-channel comments.
- Radio settings editing is limited to the fields exposed by the app (UV-5R
  family: squelch, backlight timeout, keypad beep; RT-85: squelch, keypad
  beep). Unknown image fields are preserved when applying edits.
- Location permission is optional and used only when the user requests a GPS
  Maidenhead grid locator for repeater comments; coordinates are processed
  on-device and the app has no network permission.
- The product is configuration-only. Live radio control, voice/audio, PTT,
  DMR/digital modes, and cloud sync are out of scope for v1.
- Additional chipset validation is tracked in issue #7.
