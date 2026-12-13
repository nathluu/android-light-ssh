# Upstream

Vendored by `scripts/update-terminal.sh`. Do not edit `src/` by hand (DESIGN.md §6.2.1).

- Repository: https://github.com/termux/termux-app.git
- Tag: `v0.118.3`
- Commit: `5b657c6adf4304e5198951ce815fe0205dcac29c`
- Imported: 2026-12-13
- Copied paths: `terminal-emulator/src/main/java`, `terminal-view/src/main/java`,
  `terminal-view/src/main/res`, `terminal-emulator/src/test/java`
- Patches: 0001-session-without-local-subprocess.patch 

## License

`terminal-emulator` and `terminal-view` are Apache-2.0 (derived from Jack Palevich's Terminal
Emulator for Android); the rest of termux-app is GPLv3. Upstream's `LICENSE.md` is kept verbatim
in `UPSTREAM-LICENSE.md`. This project (GPLv3) can include Apache-2.0 code.
