# Ham Config brand icon

![Ham Config launcher artwork](ham-config-icon.png)

The selected concept is a front-facing handheld VHF/UHF radio with a
display, two integrated adjustment sliders, an antenna and volume knob.
It expresses configuration rather than live radio operation and does not
tie the brand to one cable or radio manufacturer.

## Palette

| Role | sRGB |
|---|---|
| Solid icon background | `#175C50` |
| Radio and slider knobs | `#FFFFFF` |
| Display and slider tracks | `#C4EBDD` |

## Source and outputs

- The editable source of the full-color artwork is the native
  [Android vector](../../app/src/main/res/drawable/ic_launcher_foreground.xml)
  plus the launcher color in
  [colors.xml](../../app/src/main/res/values/colors.xml).
- The [monochrome vector](../../app/src/main/res/drawable/ic_launcher_monochrome.xml)
  has the same geometry with opaque white fills and transparent cutouts so
  themed launchers can tint it. API 33+ has a dedicated adaptive resource;
  the existing API 26+ resource continues to work on earlier devices.
- The 512×512 full-square PNG is the store and README asset. The exporter
  uses the central 72×72 viewport of the adaptive artwork for consistent
  proportions, with no pre-applied corner mask or shadow.

To regenerate the PNG after editing the vector or launcher color, install
Inkscape and Python 3 on a development machine, then run from the repository root:

```sh
python3 scripts/render-brand-icon.py
```

The export tool is optional and not part of the Android runtime or Gradle
build dependencies. Keep monochrome path geometry in sync with the color
vector when making changes.

## Verification

- Inspect the launcher on an actual device or emulator in its native mask
  and on a launcher supporting themed icons when available.
- Confirm the store PNG is 512×512, RGBA, sRGB, square and at most 1 MiB.
- Do not pre-round corners or add a drop shadow; the store applies its own.
- The existing package, app name, and platform-managed launch experience
  are unchanged. No custom splash screen or animation is introduced.

References:
[Android adaptive icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)
and [Google Play icon design specifications](https://developer.android.com/distribute/google-play/resources/icon-design-specifications).
