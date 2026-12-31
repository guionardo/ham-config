# Ham Config Privacy Policy

**Effective date:** 2026-12-31
**App:** Ham Config (`org.hamconfig`)
**Developer:** Guionardo Furlan (PU5AGE), Blumenau, Santa Catarina, Brazil
**Contact:** https://github.com/guionardo/ham-config/issues

## Summary

Ham Config is an offline, configuration-only utility for supported amateur
radios. The app has no network permission and does not collect, transmit, sell,
or share personal data. All radio configuration processing happens locally on
the user's device.

## Information processed on your device

- **Optional operator profile:** The station callsign, issuing and operating
  territories, declared class and status stay in app-private storage excluded
  from Android Auto Backup. Use **Operator profile → Clear profile** to remove
  the saved declaration. It is separate from radio backups and CSV exports.
  There is no location request or online lookup for this feature. As with any
  text field, text you type is visible to your device's keyboard and autofill
  services under their own settings; the app does not control those services.
- **Radio backups and configuration data:** Complete radio images, metadata
  sidecars, and edited configurations are stored locally in the app's external
  files directory (`backups/`). These files may contain your radio channels and
  settings. They are not uploaded anywhere. You can remove them from the
  Backups tab, clear the app's storage, or uninstall the app.
- **USB radio communication:** USB permission is used only to communicate with
  a connected programming cable and radio. USB device details shown on the
  Diagnostics tab are read locally and are not transmitted.
- **Location and Maidenhead grid locator (optional):** If you tap **Enable
  location**, **Refresh GPS**, or **Get GPS grid locator**, the app requests
  Android location permission and uses the device's GPS/location provider to
  calculate a Maidenhead grid locator on-device. Location coordinates are not
  transmitted, stored remotely, or used for advertising or analytics. The
  calculated grid locator may be kept in app state and, if you choose, added to
  a channel's CSV comment. The app does not request background location.
- **CSV files:** Files you choose through Android's document picker are read or
  written locally at your direction through the Storage Access Framework. The
  app does not request broad storage permissions.

## Permissions

- **USB host/device access:** Required to discover and communicate with a
  supported USB programming cable. Used only for local radio configuration.
- **Location (optional, foreground):** Used only for the on-device Maidenhead
  grid locator feature. The app remains fully functional if you deny or never
  grant location permission.
- **Network:** The app requests no `INTERNET` permission and does not connect to
  any server or cloud service.

## Data collection, sharing, and retention

- We do not operate accounts, analytics, crash-reporting services, advertising,
  or cloud storage for this app.
- We do not collect or share personal information.
- Radio backups and editor data remain on your device until you delete them,
  clear app storage, or uninstall the app. You are responsible for keeping
  known-good backups before writing to a radio.

## Children's privacy

Ham Config is a technical utility for amateur radio operators and is not
directed at children under 13. The app does not knowingly collect personal
information from anyone.

## Changes to this policy

If this policy changes, the updated version will be published in the project
repository with a new effective date. Material changes will be reflected in the
app's release notes.

## Open source

Ham Config is licensed under the GNU General Public License v3.0. Source code is
available at https://github.com/guionardo/ham-config.
