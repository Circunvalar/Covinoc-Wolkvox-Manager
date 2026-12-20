import '@testing-library/jest-dom/vitest';

// jsdom no trae matchMedia ni ResizeObserver, que Mantine usa para el modo oscuro y algunos componentes
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: (query: string) => ({
    matches: false, media: query, onchange: null,
    addListener: () => {}, removeListener: () => {},
    addEventListener: () => {}, removeEventListener: () => {}, dispatchEvent: () => false,
  }),
});
class ResizeObserverFalso {
  observe() {}
  unobserve() {}
  disconnect() {}
}
window.ResizeObserver = ResizeObserverFalso as unknown as typeof ResizeObserver;
