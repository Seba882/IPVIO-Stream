# T-101 Saved XMLTV programme preview

On a cold start, use the saved XMLTV titles and times while the full schedule is being fetched. Enable this automatically on phones, tablets and TV devices.

- `XmltvStartupCache.kt` keeps a versioned preview in app cache storage. It includes the current and next two programmes per channel, including the guide's channel mappings. The lookup is scoped to the guide sources, profile and visible channels. At most three previews of up to 4 MiB each are retained.
- `Epg.kt` reads the preview before the startup refresh wait, preserves it when the refresh is empty, and publishes the full schedule after a successful import. The TV guide and the live overlays can use the preview while archive and programme search continue to use full data.
- The preview discards finished programmes at read time. A changed guide or channel mapping uses a different key. Unit tests cover entry limits, expiry, mappings, key isolation and an interrupted write.
- Device steps are in B-032 and B-044 in the [behaviour register](../BEHAVIOUR-REGISTER.md).

The debug APK built and all 877 unit tests and 83 behaviour markers passed. An Android TV emulator displayed saved titles before the delayed XMLTV response, replaced them with the complete refreshed listing, opened the full description and kept the preview after HTTP 503. Switching the guide address isolated the previous data. Fire TV hardware testing is pending.
