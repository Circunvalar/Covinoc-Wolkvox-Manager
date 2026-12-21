import { createTheme, type MantineColorsTuple } from '@mantine/core';

/** Azul cobalto de la aplicación (el tono principal es #1d5fd1). */
const cobalto: MantineColorsTuple = [
  '#eaf1fd', '#d3e2fb', '#a8c5f6', '#7aa6f1', '#5089ea',
  '#3473e2', '#1d5fd1', '#1650b4', '#124394', '#0e3574',
];

/**
 * Tonos del modo oscuro: azul noche en lugar de gris. Mantine usa [0] para el texto, [2] para el
 * texto suave, [6] y [7] para superficies y [8] y [9] para lo más hondo.
 */
const noche: MantineColorsTuple = [
  '#e3ecf9', '#c3d1e6', '#97a9c4', '#7489a8', '#4c6185',
  '#2b3f62', '#1a2b48', '#111f36', '#0c182b', '#08111f',
];

const letra = '"Onest Variable", "Segoe UI", system-ui, -apple-system, Roboto, Arial, sans-serif';

export const tema = createTheme({
  primaryColor: 'cobalto',
  primaryShade: { light: 6, dark: 5 },
  colors: { cobalto, dark: noche },
  black: '#102a4c',
  fontFamily: letra,
  fontFamilyMonospace: 'ui-monospace, "Cascadia Code", Consolas, "Courier New", monospace',
  headings: {
    fontFamily: letra,
    fontWeight: '650',
    sizes: {
      h1: { fontSize: '2rem', lineHeight: '1.15' },
      h2: { fontSize: '1.375rem', lineHeight: '1.25' },
      h3: { fontSize: '1.125rem', lineHeight: '1.3' },
      h4: { fontSize: '1rem', lineHeight: '1.35' },
    },
  },
  radius: { xs: '4px', sm: '6px', md: '8px', lg: '14px', xl: '20px' },
  defaultRadius: 'md',
  cursorType: 'pointer',
});
