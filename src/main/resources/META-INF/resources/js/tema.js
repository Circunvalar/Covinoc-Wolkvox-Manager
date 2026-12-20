// Modo claro / oscuro. Se carga antes de los estilos para que la página no parpadee al abrir.
// La elección queda en este navegador: 'claro', 'oscuro' o 'sistema' (sigue al sistema operativo).
(function () {
    var CLAVE = 'alertas-tema';

    function leer() {
        try {
            var v = localStorage.getItem(CLAVE);
            return v === 'claro' || v === 'oscuro' ? v : 'sistema';
        } catch (e) {
            return 'sistema';
        }
    }

    function aplicar(tema) {
        var raiz = document.documentElement;
        if (tema === 'claro') raiz.setAttribute('data-theme', 'light');
        else if (tema === 'oscuro') raiz.setAttribute('data-theme', 'dark');
        else raiz.removeAttribute('data-theme');
    }

    window.temaAlertas = {
        actual: leer,
        elegir: function (tema) {
            try {
                if (tema === 'sistema') localStorage.removeItem(CLAVE);
                else localStorage.setItem(CLAVE, tema);
            } catch (e) { /* sin almacenamiento: se aplica solo mientras la página esté abierta */ }
            aplicar(tema);
        },
    };
    aplicar(leer());
})();
