# PHANTOM

Open-source Android app virtualizer for privacy. Guest apps run inside PHANTOM with
per-guest fake identifiers and per-guest network settings.

Status: pre-alpha. Not a security boundary: guests share the host app's UID, and the
controls are hooks and a VPN. See docs for the threat model.

- app: PHANTOM host (placeholder)
- probe: test app that prints what an app can read about the device
