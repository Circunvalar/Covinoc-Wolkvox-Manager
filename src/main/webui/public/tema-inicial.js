// Aplica el modo claro u oscuro antes de que cargue la página, para que no parpadee.
// Es un archivo aparte (no un script en línea) porque la política de seguridad no permite scripts en línea.
(function () {
  var valor = 'auto';
  try {
    valor = localStorage.getItem('mantine-color-scheme-value') || 'auto';
    // Elección guardada por la versión anterior de la página
    var anterior = localStorage.getItem('alertas-tema');
    if (anterior && !localStorage.getItem('mantine-color-scheme-value')) {
      valor = anterior === 'oscuro' ? 'dark' : anterior === 'claro' ? 'light' : 'auto';
      localStorage.setItem('mantine-color-scheme-value', valor);
    }
  } catch (e) { /* sin almacenamiento */ }
  if (valor !== 'light' && valor !== 'dark') {
    valor = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
  }
  document.documentElement.setAttribute('data-mantine-color-scheme', valor);
})();
