/// <reference types="vitest/config" />
import { resolve } from 'node:path';
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import { convertCssVariables, defaultCssVariablesResolver, DEFAULT_THEME, mergeMantineTheme } from '@mantine/core';
import { tema } from './src/tema';

/**
 * La página corre con una política de seguridad estricta (CSP: style-src 'self'), que no deja que
 * Mantine meta sus estilos con etiquetas <style>. Por eso las variables de color del tema se
 * calculan aquí, al compilar, y salen en un archivo .css normal (virtual:variables-tema.css).
 */
function variablesTema(): Plugin {
  const id = 'virtual:variables-tema.css';
  const interno = '\0' + id;
  return {
    name: 'variables-tema',
    resolveId: (fuente) => (fuente === id ? interno : null),
    load(cargado) {
      if (cargado !== interno) return null;
      const t = mergeMantineTheme(DEFAULT_THEME, tema);
      return convertCssVariables(defaultCssVariablesResolver(t), ':root');
    },
  };
}

export default defineConfig({
  plugins: [react(), variablesTema()],
  build: {
    // La página compilada se guarda en el repositorio y entra al .jar como archivos normales,
    // así el equipo que compila el .jar no necesita Node (npm run build antes de cada commit).
    outDir: resolve(import.meta.dirname, '../resources/META-INF/resources'),
    emptyOutDir: true,
    // Nada en línea (ni imágenes en base64): todo sale como archivo por la CSP
    assetsInlineLimit: 0,
    rollupOptions: {
      input: {
        index: resolve(import.meta.dirname, 'index.html'),
        login: resolve(import.meta.dirname, 'login.html'),
      },
    },
  },
  server: {
    port: 5173,
    strictPort: true,
    // npm run dev: la página la sirve Vite (recarga en vivo) y el resto va a Quarkus (mvn quarkus:dev)
    proxy: {
      '/api': 'http://localhost:8080',
      '/q': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/pruebas/preparar.ts'],
    css: false,
  },
});
