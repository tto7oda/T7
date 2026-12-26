# T7 Interface Architecture

## Product boundary

T7 is a new presentation layer and product experience built on the existing Telegram/ExteraGram client. It is not a new messaging backend.

The T7 layer owns:
- brand identity and application chrome;
- navigation layout and screen composition;
- reusable visual components, typography, spacing, color and motion;
- T7 profile presentation and cosmetics;
- Market, Collections, Themes, Plus and other T7-owned surfaces.

The existing Telegram/ExteraGram core remains authoritative for:
- accounts and authorization;
- Telegram API and network operations;
- chats, dialogs, messages and message actions;
- calls, media, downloads and notifications;
- Telegram permissions, lifecycle and background services;
- the existing plugin runtime.

## Layering

```text
T7 Presentation
  Brand / Shell / Navigation / Screens / Design System
                    |
             T7 Integration
  Destination mapping / actions / state adapters
                    |
        Telegram + ExteraGram Core
  Accounts / API / Messages / Calls / Media / Plugins
```

Presentation code must not duplicate Telegram storage, API requests, account ownership,
notification delivery or message state. A screen asks the integration layer to perform
an action; the integration layer delegates to the existing core.

## Navigation foundation

`T7NavigationState.kt` defines stable T7 destinations, configurable top-level tabs,
an immutable render snapshot, and a small controller for tab selection and detail
history. It intentionally does not instantiate Telegram fragments or take over Android
back handling. The host integration must map destinations to existing or new screens
and preserve their lifecycle.

Default tabs are Chats, Calls, Contacts and Profile. They are initial defaults, not a
fixed product decision: the tab model supports reordering, hiding and adding T7-owned
destinations without changing Telegram core code.

## Screen migration order

1. **Shell and brand** — app identity, window surfaces, top/bottom navigation, routing,
   insets, accessibility and responsive layout.
2. **Profile** — one shared renderer for the real profile and Profile Studio preview;
   account-scoped cosmetics; Telegram avatar geometry; banner crop and animation.
3. **Chats and conversation** — new list and conversation presentation while retaining
   existing dialog/message adapters and actions.
4. **Settings and secondary surfaces** — settings, Market, Collections, Themes,
   Achievements, Plus, Gifts and plugin catalogue.
5. **Hardening** — performance, process recreation, multi-account isolation, accessibility,
   small/large screens, regression tests and release builds.

## Non-negotiable implementation rules

- Do not replace Telegram networking, storage or message lifecycle to achieve visual changes.
- Do not mix old and new copies of the same screen in the shipped navigation.
- Do not claim a screen is migrated until its real actions are connected and tested.
- Cosmetics are scoped to the owning Telegram account/user, never shared globally.
- Avatar decorations must be composed against the actual Telegram avatar bounds and
  clipping shape; banners must have explicit aspect ratio, crop and playback behavior.
- WEBM banners require a real video renderer and lifecycle handling, not bitmap loading.
- Every navigation item and visible control must have a real action or be clearly disabled.
- Keep migrations incremental and buildable; do not merge an unverified redesign branch
  into the base branch.

## Current implementation status

- Added semantic T7 design tokens in `T7DesignSystem.kt`.
- Added an initial T7 navigation state/controller in
  `com.exteragram.messenger.t7.navigation.T7NavigationState.kt`.
- The navigation controller is not yet wired to `LaunchActivity` or the visible UI.
- Existing Telegram screens are not yet replaced. The next implementation step is to
  map the current host navigation and lifecycle, then introduce the first visible T7
  shell surface without disrupting dialog and message behavior.
