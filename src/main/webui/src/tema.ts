import { createTheme, type MantineColorsTuple } from '@mantine/core';

/** Morado de la aplicación (el mismo tono de Teams que usaba la versión anterior: #5b5fc7). */
const marca: MantineColorsTuple = [
  '#eef0fb', '#dcdff6', '#b8bdee', '#9399e5', '#767cdc',
  '#666bd4', '#5b5fc7', '#4b4fb0', '#41449a', '#33367d',
];

export const tema = createTheme({
  primaryColor: 'marca',
  primaryShade: { light: 6, dark: 4 },
  colors: { marca },
  fontFamily: '"Segoe UI", system-ui, -apple-system, Roboto, "Helvetica Neue", Arial, sans-serif',
  fontFamilyMonospace: 'ui-monospace, "Cascadia Code", Consolas, "Courier New", monospace',
  headings: { fontFamily: '"Segoe UI", system-ui, -apple-system, Roboto, "Helvetica Neue", Arial, sans-serif' },
  defaultRadius: 'md',
  cursorType: 'pointer',
});
