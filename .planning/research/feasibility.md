# Initial Feasibility Research

## Findings

- Android USB Host enumerates connected devices and exposes bulk/control
  endpoints; apps should declare `android.hardware.usb.host` and request device
  permission at runtime.
- `usb-serial-for-android` provides a practical starting point for common
  FTDI, CH34x/CH340, CP210x, PL2303, and CDC adapters without root access.
- CHIRP supports both the Baofeng UV-5R family and Retevis RT-85. Its drivers
  are useful protocol references, but they do not eliminate the need for
  hardware validation.
- CHIRP CSV is the practical portable interchange format for memory channels.
  Its header and values must remain CHIRP-compatible. Radio `.img` files are
  model-specific images and should remain driver-specific backups rather than
  the shared data model.
- UV-5R firmware generations can have incompatible clone formats. RT-85 users
  also report cable/driver and firmware-specific read failures.

## Consequences for the Plan

1. Build and test USB transport independently from radio protocols.
2. Treat each radio driver and firmware variant as a compatibility boundary.
3. Read and preserve complete images before enabling writes.
4. Keep unknown image bytes intact during edits.

## Sources

- Android USB Host: https://developer.android.com/develop/connectivity/usb/host
- usb-serial-for-android: https://github.com/mik3y/usb-serial-for-android
- CHIRP supported radio list: https://www.retevis.com/blog/chirp-programming
- CHIRP UV-5R protocol notes: https://github.com/Tamooj/ht-dhirp/blob/main/docs/PROTOCOL.md
- CHIRP RT-85 support issue/history: https://chirpmyradio.com/issues/8575
