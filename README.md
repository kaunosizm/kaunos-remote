# KSHOT

KSHOT is a lightweight, mobile-first 3D arcade FPS prototype built with Three.js and Capacitor.

## Play on the web
The GitHub Pages workflow publishes the Vite build. Enable Pages with **GitHub Actions** as the source in repository settings if it is not already enabled.

## Android APK
Every push to `main` runs the Android build workflow. Download the debug APK from the workflow run's **Artifacts** section.

## Controls
- Mobile: left virtual stick to move, drag the right side to look, FIRE to tag targets, JUMP to hop.
- Desktop: WASD to move, mouse to look (click the game to lock pointer), Space to jump, click to fire.

## Prototype features
- Compact 3D training arena
- Moving practice bots; targets disappear when tagged (no graphic effects)
- Health, score, timer, pause and restart
- Touch-friendly controls and responsive layout

This is an offline single-player prototype. No account or network connection is required to play after the app is installed.
