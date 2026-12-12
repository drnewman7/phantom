# How PHANTOM works

**Loading a guest.** The guest's code is loaded from its real APK (or from the APK stored in
PHANTOM for apps installed with "Install APK"). PHANTOM does not copy or change it.

**Slots.** Each running guest gets a slot, which is a separate process (`:g0` to `:g9`) with its own
window. The slot's manifest entry is a stub; at launch PHANTOM replaces the stub with the guest's
Activity through a custom `Instrumentation`.

**Contexts.** The guest sees a `GuestContext` that reports its own package name, its own
resources and a private data folder inside PHANTOM.

**Hooks (all Java level, all logged):**

- `android_id`: answered from a proxy over the Settings provider
- installed apps: filtered through a proxy over the package manager
- Google's device ID, contacts, calendar, media: refused at the content provider level
- system calls: PHANTOM's name is given as the caller, since the guest doesn't own the user id
- location, Wi-Fi details, clipboard: the system service binder is wrapped
- proxy: a local proxy inside the guest process forwards to your SOCKS5 or HTTP proxy

**What this can't do.** There is no native-code layer yet. File paths, raw sockets and code that
talks to the system directly are not covered. Permissions are a policy inside PHANTOM, not Android's.
