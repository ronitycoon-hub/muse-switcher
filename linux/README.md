# Muse Switcher on Linux

Muse Switcher runs on Arch Linux, Omarchy, Debian, Ubuntu, Fedora, and other
popular Linux distributions. Linux is the reference platform of this fork:
it was finalized end to end first (Linux FINAL in v2.0.0), and the other
platforms were then brought to parity.

Everything the desktop app does is here: multi-account isolation, quota
tracking, group chats, team chat (Room mode) with a configurable
orchestrator, the local task board, Kantor 3D office, Phone Link /
Muse Relay, a collapsible toolbar, responsive layout, in-app Help, and
three interface languages (English, Bahasa Indonesia, Simplified
Chinese). Downloads and updates come from this repository,
[wisnurafi/muse-switcher](https://github.com/wisnurafi/muse-switcher).

Download the package for your system from the
[GitHub Releases page](https://github.com/wisnurafi/muse-switcher/releases/latest):

- Arch Linux / Omarchy: `.pkg.tar.zst`
- Debian / Ubuntu: `.deb`
- Fedora: `.rpm`
- Other distributions: `.AppImage`

## Install

Arch Linux / Omarchy:

```bash
sudo pacman -U Muse-Switcher-*-Linux-x64.pkg.tar.zst
```

Debian / Ubuntu:

```bash
sudo apt install ./Muse-Switcher-*-Linux-x64.deb
```

Fedora:

```bash
sudo dnf install ./Muse-Switcher-*-Linux-x64.rpm
```

AppImage:

```bash
chmod +x Muse-Switcher-*-Linux-x64.AppImage
./Muse-Switcher-*-Linux-x64.AppImage
```

## Build from source

You need Node.js 20 or newer, Rust, and the WebKitGTK 4.1 development
packages for your distribution.

```bash
npm ci
npm run build:linux
```

The packages are written under
`windows/src-tauri/target/release/bundle/`. The folder name is historical:
the same Tauri code builds the Windows and Linux desktop apps.

On Arch Linux you can also build the native package with:

```bash
cd linux
makepkg -si
```
