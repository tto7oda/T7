# T7 for Android

**T7** is an independent Android messaging client project built on the open-source
[AyuGram4A](https://github.com/AyuGram/AyuGram4A) codebase.

The goal of T7 is to preserve the reliable messaging foundation while developing
a distinct identity, interface, and set of customization features.

> T7 is an independent community project. It is not affiliated with or endorsed by
> Telegram, AyuGram, or the upstream projects.

## Project status

T7 is currently in active development. The items below describe the project direction,
not a promise that every feature is already available.

### Planned T7 features

- A distinct T7 visual identity, app icon, and interface.
- A dedicated T7 settings area, separate from inherited client settings.
- Profile customization visible to other T7 users.
- Profile frames, banners, badges, and cosmetic collections.
- Optional T7 Plus subscription with additional cosmetic features.
- Performance-conscious animations and visual effects.

Core messaging functionality will continue to be based on the upstream code and will be
adapted carefully as T7 develops.

## Upstream acknowledgements

T7 builds upon the work of the AyuGram4A project and its upstream contributors.
Please visit and support the original projects:

- [AyuGram4A](https://github.com/AyuGram/AyuGram4A)
- [exteraGram](https://github.com/exteraSquad/exteraGram)
- [Telegraher](https://github.com/nikitasius/Telegraher)
- [Cherrygram](https://github.com/arsLan4k1390/Cherrygram)
- [Nagram](https://github.com/NextAlone/Nagram)
- [Telegram FOSS](https://github.com/Telegram-FOSS-Team/Telegram-FOSS)

### Build compatibility helpers

The original AyuGram4A source references two compatibility classes that are not
available from its public source checkout: `AyuMessageUtils` and `AyuHistoryHook`.
T7 includes GPL-2.0 implementations adapted from
[Fun4Android/NotSoAndroidAyuGram](https://github.com/Fun4Android/NotSoAndroidAyuGram).
The upstream AyuGram and other applicable copyright notices are retained.

T7 retains the applicable upstream license notices. This project is distributed under
the terms required by its inherited open-source components. See [LICENSE](LICENSE).

## Development

The Android application is built with Gradle. Build configuration, signing credentials,
Telegram API credentials, Firebase configuration, and release automation still need
to be reviewed and configured specifically for T7 before publishing builds.

Do not commit private signing keys, API secrets, or personal service credentials.

## Contributing

Issues, bug reports, testing, and thoughtful contributions are welcome. Please open an
issue before making large architectural changes so that work can be coordinated.

---

**T7** — a distinct client experience, built on open-source foundations.
