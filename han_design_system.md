---
name: "HAN — Host Area Network"
description: "A minimalist, high-precision network intelligence design system built on crisp white/slate surfaces, deep navy and electric blue primaries, and semantic signal status tokens."
---

## Overview

**HAN (Host Area Network)** — *"Know Your Network. Wherever You Are."* — is a local-first network intelligence and signal diagnostics application for Android and responsive web. The interface projects calm technical authority: crisp white and cool light-grey surfaces, deep navy anchors, electric blue primary actions, and restrained semantic colors (emerald green, warm amber, crimson red) reserved strictly for signal quality and connectivity status.

Designed for clarity under real-world conditions—from a quiet university library to a basement lab—the UI avoids gaming aesthetics, neon glows, decorative gradients, and cluttered telemetry walls. Every view centers on one primary diagnostic truth, supported by tabular-numeral metrics, clean hairline borders, and generous whitespace.

## Colors

The palette pairs a deep **Command Navy** (`#001D3F` / `#13325B`) and **Telemetry Blue** (`#0051D5`) with cool neutral slate surfaces (`#F8F9FF`, `#FFFFFF`, `#EFF4FF`). In dark mode, surfaces step into deep maritime slate (`#031427`, `#0B1C30`, `#102034`)—never pure black—to prevent text halation during night diagnostics.

- **Primary & Secondary:** Navy grounds navigation shells and headers; Telemetry Blue drives primary CTAs such as *Start Speed Test* and *Save This Location*.
- **Semantic Signal Status:** Emerald (`success`) indicates Excellent signal/speed, Amber (`warning`) indicates Fair/Moderate conditions, and Crimson (`error`) indicates Weak/Poor connectivity. Color is always paired with an icon and text label.

```yaml
colors:
  light:
    primary: "#001D3F"
    on-primary: "#FFFFFF"
    primary-container: "#13325B"
    on-primary-container: "#D6E3FF"
    secondary: "#0051D5"
    on-secondary: "#FFFFFF"
    secondary-container: "#DBE1FF"
    on-secondary-container: "#00174B"
    tertiary: "#301600"
    on-tertiary: "#FFFFFF"
    tertiary-container: "#FFDCC2"
    on-tertiary-container: "#4C2700"
    success: "#047857"
    on-success: "#FFFFFF"
    success-container: "#ECFDF5"
    on-success-container: "#065F46"
    warning: "#B45309"
    on-warning: "#FFFFFF"
    warning-container: "#FFFBEB"
    on-warning-container: "#92400E"
    error: "#BA1A1A"
    on-error: "#FFFFFF"
    error-container: "#FFDAD6"
    on-error-container: "#93000A"
    background: "#F8F9FF"
    on-background: "#0B1C30"
    surface: "#F8F9FF"
    surface-dim: "#CBDBF5"
    surface-bright: "#FFFFFF"
    surface-container-lowest: "#FFFFFF"
    surface-container-low: "#EFF4FF"
    surface-container: "#E5EEFF"
    surface-container-high: "#DCE9FF"
    surface-container-highest: "#D3E4FE"
    on-surface: "#0B1C30"
    surface-variant: "#E0E2EC"
    on-surface-variant: "#43474E"
    outline: "#74777F"
    outline-variant: "#C4C6D0"
    inverse-surface: "#213145"
    inverse-on-surface: "#EAF1FF"
    inverse-primary: "#ACC7F9"
  dark:
    primary: "#ACC7F9"
    on-primary: "#113059"
    primary-container: "#13325B"
    on-primary-container: "#D6E3FF"
    secondary: "#B4C5FF"
    on-secondary: "#002A78"
    secondary-container: "#003EA8"
    on-secondary-container: "#DBE1FF"
    tertiary: "#F9BA84"
    on-tertiary: "#4C2700"
    tertiary-container: "#4E2800"
    on-tertiary-container: "#FFDCC2"
    success: "#6EE7B7"
    on-success: "#022C22"
    success-container: "#064E3B"
    on-success-container: "#D1FAE5"
    warning: "#FCD34D"
    on-warning: "#451A03"
    warning-container: "#78350F"
    on-warning-container: "#FEF3C7"
    error: "#FFB4AB"
    on-error: "#690005"
    error-container: "#93000A"
    on-error-container: "#FFDAD6"
    background: "#031427"
    on-background: "#D3E4FE"
    surface: "#031427"
    surface-dim: "#000F21"
    surface-bright: "#2A3A4F"
    surface-container-lowest: "#000F21"
    surface-container-low: "#0B1C30"
    surface-container: "#102034"
    surface-container-high: "#1B2B3F"
    surface-container-highest: "#26364A"
    on-surface: "#D3E4FE"
    surface-variant: "#43474E"
    on-surface-variant: "#C4C6D0"
    outline: "#8E9099"
    outline-variant: "#43474E"
    inverse-surface: "#D3E4FE"
    inverse-on-surface: "#213145"
    inverse-primary: "#445F8B"
```

## Typography

HAN pairs **Red Hat Text** for geometric, technical headings with **Radio Canada Big** for highly legible body copy and **Red Hat Mono** for IP addresses, dBm readings, channels, and tabular telemetry. Every numeric metric (`Mbps`, `ms`, `dBm`, `%`) uses `tabular-nums` so live updates never jitter horizontally.

```yaml
typography:
  display-lg:
    fontFamily: "Red Hat Text"
    fontSize: 44px
    fontWeight: 700
    lineHeight: 52px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Red Hat Text"
    fontSize: 32px
    fontWeight: 700
    lineHeight: 38px
    letterSpacing: -0.25px
  headline-lg:
    fontFamily: "Red Hat Text"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.25px
  headline-md:
    fontFamily: "Red Hat Text"
    fontSize: 22px
    fontWeight: 600
    lineHeight: 28px
    letterSpacing: 0px
  title-lg:
    fontFamily: "Red Hat Text"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  title-md:
    fontFamily: "Red Hat Text"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: 0px
  body-lg:
    fontFamily: "Radio Canada Big"
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-md:
    fontFamily: "Radio Canada Big"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Radio Canada Big"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0.1px
  label-lg:
    fontFamily: "Radio Canada Big"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0.1px
  label-md:
    fontFamily: "Radio Canada Big"
    fontSize: 12px
    fontWeight: 600
    lineHeight: 16px
    letterSpacing: 0.2px
  label-sm:
    fontFamily: "Radio Canada Big"
    fontSize: 11px
    fontWeight: 600
    lineHeight: 14px
    letterSpacing: 0.3px
  mono-lg:
    fontFamily: "Red Hat Mono"
    fontSize: 24px
    fontWeight: 600
    lineHeight: 30px
    letterSpacing: -0.25px
  mono-md:
    fontFamily: "Red Hat Mono"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0px
  mono-sm:
    fontFamily: "Red Hat Mono"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Desktop web uses a persistent 256px left navigation sidebar with a fluid 12-column dashboard grid (`max-width: 1280px`, `24px` gutters). Tablet (`768px`) collapses the sidebar to a compact rail or drawer and uses a 2-column card grid. Android mobile (`390px`) uses a single-column scroll layout with `16px` page margins, `12px` card gaps, and a fixed Material 3-inspired bottom navigation bar with a *More* sheet for secondary tools.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  section: 32px
  page-margin: 24px
```

## Elevation & Depth

Hierarchy relies on **tonal surface layering** and **hairline 1px borders** (`outline-variant`) rather than heavy drop shadows. Cards sit on `surface-container-lowest` (`#FFFFFF` in light mode, `#000F21` in dark mode) over a `surface` (`#F8F9FF` / `#031427`) canvas, with a subtle `shadow-sm` only on floating modals, bottom sheets, and interactive popovers.

## Shapes

Cards and data containers use a crisp `16px` (`lg`) radius, inner metric tiles and inputs step down to `12px` (`md`), and status badges or pills use `full` (`9999px`) or `8px` (`DEFAULT`).

```yaml
rounded:
  sm: 6px
  DEFAULT: 8px
  md: 12px
  lg: 16px
  xl: 24px
  full: 9999px
```

## Motion & Micro-interaction

Motion is crisp, purposeful, and restrained. Button and tab state transitions resolve in `100ms`; modal sheets and drawers enter in `220ms` with smooth deceleration. Live telemetry graphs and speed gauges animate smoothly without decorative pulsing. Honor `prefers-reduced-motion`.

```yaml
motion:
  state-change:
    duration: 100ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 220ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  surface-exit:
    duration: 150ms
    delay: 0ms
    timingFunction: cubic-bezier(0.3, 0, 1, 1)
```

## Voice & Content Strategy

- **Tone of voice:** Clear, objective, diagnostic, and reassuring. State measurements directly ("-48 dBm • Excellent Wi-Fi") without marketing fluff.
- **Capitalisation:** Sentence case for headings, labels, and descriptions; Title Case for navigation items and primary location names (*My Signal Places*, *Room 202*).
- **Terminology:** Always distinguish *Measured* values from *Unavailable* hardware fields ("Unavailable on this device" rather than `N/A` or `0`). Clearly label prototype metrics as *Sample Demo Data*.
- **Numbers & units:** Always include units (`85.4 Mbps`, `18 ms`, `-48 dBm`, `0.0%`). Format timestamps consistently (`Dec 11, 2026 • 11:42 AM`).

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Badge** → `@components/badge.html` — `badge-numeric`, `badge-dot`
- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Modal** → `@components/modal.html` — `modal-standard`, `modal-alert`, `modal-drawer`
- **Table** → `@components/table.html` — `table-standard`, `table-interactive`, `table-selectable`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
