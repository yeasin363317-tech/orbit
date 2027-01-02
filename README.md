<div align="center">

# Orbit

### All your AI, around you.

**One Android app for all your AI accounts — Muse, ChatGPT, Gemini, Claude, DeepSeek, Grok and Perplexity — each in its own sealed container, on your phone only.**

<p>
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android-3DDC84">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-native-7F52FF">
  <img alt="Version" src="https://img.shields.io/badge/version-0.1.1-F2B544">
  <img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue">
  <img alt="Privacy" src="https://img.shields.io/badge/server-none%2C%20ever-111111">
  <img alt="Made in Bangladesh" src="https://img.shields.io/badge/Made%20in-Bangladesh-006A4E">
</p>

> **No Orbit server. No analytics. No telemetry. Your sessions never leave your phone.**

</div>

---

## Features

| Feature | What it does |
|---|---|
| **Multi-account containers** | Add many accounts per provider. Each signs in on the provider's own page and stays in its own isolated WebView profile (`MULTI_PROFILE`), with a cookie-vault fallback on older WebViews. |
| **Fast switching** | Chip switcher inside the chat screen. Smooth 220 ms transitions, 160–170 ms on low-end phones, reduced-motion respected. |
| **Official provider logos** | Every AI shows its own brand mark in the account list, switcher and add-account screen. No generic icons, no emoji. |
| **Broadcast** | Write one prompt; Orbit copies it and walks you through each account to paste and send. Deliberately assisted, not silent automation, so accounts are not flagged for bot behaviour. |
| **Type streaming** | Replies stream natively inside each provider. Orbit's own screens use progressive text reveal and a typing indicator. |
| **PIN lock** | Optional lock on app open. |
| **Encrypted backup** | Export/import your account list as an AES-256-GCM encrypted file with your passphrase. Sessions are never put in the backup file; you sign in again on a new phone, by design. |
| **Light on RAM** | At most 3 WebViews alive. Built for 6 GB phones. |

## Screenshots

<div align="center">

<!-- Screenshot upload pending: docs/screenshots/orbit-preview.png will be added here. -->

| Home | Add account | Chat switcher | Broadcast | Settings |
|---|---|---|---|---|
| _coming soon_ | _coming soon_ | _coming soon_ | _coming soon_ | _coming soon_ |

</div>

## Privacy — your data stays yours

Orbit is local-first and server-free:

- Sign-in happens on each provider's own page; Orbit never sees your password.
- Sessions live in per-account WebView storage on your device only.
- There is no Orbit account, no sync server, no analytics, no update phone-home.
- The only network traffic is the AI sites you open.
- Backup is an encrypted file you export and keep yourself.

## How it works

1. **Add accounts** — pick a provider, or any custom AI site by URL. Name it, sign in.
2. **Switch instantly** — tap a chip to jump between accounts; each stays signed in.
3. **Broadcast** — one prompt, guided through every account you choose.

## Build from source

Requirements: JDK 21, Android SDK 36, Gradle 8.14.3.

```bash
git clone https://github.com/yeasin363317-tech/orbit.git
cd orbit
gradle assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Roadmap

- Group tasks with a manager account that summarises — assisted, approval-first, no reverse-engineered private protocols.
- Quota display where a provider exposes it visibly.
- Screenshots and a signed release build.

<details>
<summary><strong>Notes and honest limits</strong></summary>

- Google sign-in inside WebView may be blocked by Google policy for some providers, notably Gemini. Test your sign-in flow after installing.
- Using multiple accounts to dodge provider limits can violate provider terms and may get accounts limited or banned. Orbit is a container and switcher; how accounts are used is your responsibility.
- Provider sites change; containers may need updates when they do.
- v0.1.1 fixes the first on-device bugs (keyboard overlap, white dialogs, splash/black frame, white flash on account switch, launcher icon, blank screens after switch, Settings/bottom-bar overlap, bottom-tab and status-bar insets). It has not yet passed the KM5 retest; see the open change-log issue for the phone-test checklist.

</details>

## Credits

- **Motion design and icon set:** Claude, in an external AI design pass — transition timings, easing curves and the 20-icon SVG/vector set.
- **Reference projects** that inspired the idea: [ldjx7/multi-agent-account-manager](https://github.com/ldjx7/multi-agent-account-manager) and [itsmebillah/headquarter](https://github.com/itsmebillah/headquarter), both Apache-2.0. Orbit is a clean-room build, not a fork; no code was copied.
- **Provider logos** are official brand marks via [Simple Icons](https://simpleicons.org) and Wikimedia Commons, used nominatively for identification only. All trademarks belong to their owners. Orbit is not affiliated with Meta, OpenAI, Google, Anthropic, DeepSeek, xAI or Perplexity.

## License

Apache-2.0. See [LICENSE](LICENSE).

---

<div align="center">

**Made in Bangladesh**

<sub>Orbit — all your AI, around you.</sub>

</div>
