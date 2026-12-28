import { defineConfig } from 'vite';

export default defineConfig({
  // GitHub Pages publishes this project under /kaunos-remote/.
  // Capacitor uses the same build locally, where the base is ignored by the native WebView.
  base: '/kaunos-remote/'
});
