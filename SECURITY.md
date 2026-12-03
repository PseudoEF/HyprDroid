# Security policy

HyprDroid is in public Alpha. Security fixes go into the latest Alpha build only.

## Reporting a vulnerability

Please report vulnerabilities privately through
[GitHub security advisories](https://github.com/PseudoEF/HyprDroid/security/advisories/new),
not in public issues. Include the build (Settings → About), the device and Android version, and
the steps to reproduce.

Areas we especially care about:

- dotfile import (`hyprdroid.toml` is data only and must never run code);
- package installation from the signed catalog (signatures, catalog revision pinning, archive limits);
- the isolated Lua worker that renders package tiles;
- anything that leaks data from HyprDroid to other apps.

## Out of scope

Behaviour that requires root, an unlocked bootloader, or adb access to the device you control.
