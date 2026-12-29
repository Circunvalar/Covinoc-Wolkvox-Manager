import { createTheme, type MantineColorsTuple } from '@mantine/core';

/** Azul acero de la aplicación (el tono principal es #2563a6). */
const acero: MantineColorsTuple = [
  '#e8f0f9', '#cfdff0', '#a6c3e3', '#7aa5d5', '#5289c6',
  '#3a76b8', '#2563a6', '#1d5089', '#173f6c', '#112f51',
];

/**
 * Tonos del modo oscuro: azul marino profundo en lugar de gris. Mantine usa [0] para el texto,
 * [2] para el texto suave, [4] y [5] para bordes, [7] para superficies y [9] para lo más hondo.
 */
const noche: MantineColorsTuple = [
  '#e2eaf4', '#c3d0e0', '#8da1ba', '#6f84a0', '#3a5272',
  '#26395a', '#1a2c47', '#0f1d31', '#0b1727', '#08121f',
];

const letra = '"Public Sans Variable", "Segoe UI", system-ui, -apple-system, Roboto, Arial, sans-serif';

export const tema = createTheme({
  primaryColor: 'acero',
  primaryShade: { light: 6, dark: 5 },
  colors: { acero, dark: noche },
  black: '#14263d',
  fontFamily: letra,
  fontFamilyMonospace: 'ui-monospace, "Cascadia Code", Consolas, "Courier New", monospace',
  headings: {
    fontFamily: letra,
    fontWeight: '600',
    sizes: {
      h1: { fontSize: '1.5rem', lineHeight: '1.2' },
      h2: { fontSize: '1.2rem', lineHeight: '1.25' },
      h3: { fontSize: '1rem', lineHeight: '1.3' },
      h4: { fontSize: '.9rem', lineHeight: '1.35' },
    },
  },
  radius: { xs: '2px', sm: '4px', md: '5px', lg: '6px', xl: '8px' },
  defaultRadius: 'sm',
  cursorType: 'pointer',
});
