import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';

function offlineShell(): Plugin {
  return {
    name: 'krikbuzz-offline-shell',
    apply: 'build',
    enforce: 'post',
    generateBundle(_, bundle) {
      const publicFiles = ['manifest.webmanifest', 'icon-192.png', 'icon-512.png'];
      const template = readFileSync(new URL('./pwa/sw.js', import.meta.url), 'utf8');
      const files = [...new Set(['index.html', ...publicFiles, ...Object.keys(bundle)])]
        .filter(name => !name.endsWith('.map')).sort();
      const hash = createHash('sha256').update(template);
      for (const name of files) {
        hash.update(name);
        const entry = bundle[name];
        if (entry) hash.update(entry.type === 'chunk' ? entry.code : entry.source);
        else hash.update(readFileSync(new URL('./public/' + name, import.meta.url)));
      }
      const worker = template.replace('__CACHE_VERSION__', hash.digest('hex').slice(0, 16))
        .replace('__PRECACHE_URLS__', JSON.stringify(files.map(name => '/' + name)));
      this.emitFile({ type: 'asset', fileName: 'sw.js', source: worker });
    }
  };
}

export default defineConfig({ plugins: [react(), tailwindcss(), offlineShell()] });
