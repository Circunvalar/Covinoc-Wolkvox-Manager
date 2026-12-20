// Página de inicio de sesión local. No usa api.js porque api.js recarga la página con un 401.
const formulario = document.getElementById('formulario');
const mensaje = document.getElementById('mensaje');
const boton = document.getElementById('entrar');

function mostrar(texto) {
    mensaje.className = texto ? 'mensaje mensaje-error' : '';
    mensaje.textContent = texto || '';
}

async function llamar(metodo, ruta, cuerpo) {
    const r = await fetch('/api/acceso' + ruta, {
        method: metodo,
        headers: { 'X-Requested-With': 'XMLHttpRequest', 'Content-Type': 'application/json', Accept: 'application/json' },
        body: cuerpo ? JSON.stringify(cuerpo) : undefined,
    });
    let datos = null;
    try { datos = await r.json(); } catch (e) { /* sin cuerpo */ }
    if (!r.ok) throw new Error(datos?.mensaje || `Error ${r.status}`);
    return datos;
}

formulario.addEventListener('submit', async (e) => {
    e.preventDefault();
    const usuario = document.getElementById('usuario').value.trim();
    const clave = document.getElementById('clave').value;
    if (!usuario || !clave) {
        mostrar('Escribe tu usuario y tu clave.');
        return;
    }
    boton.disabled = true;
    mostrar('');
    try {
        await llamar('POST', '/entrar', { usuario, clave });
        location.replace('/');
    } catch (err) {
        mostrar(err.message);
        boton.disabled = false;
        document.getElementById('clave').select();
    }
});

llamar('GET', '/estado').then(estado => {
    if (!estado.activo) {
        location.replace('/');
    } else if (!estado.maestroConfigurado) {
        mostrar('Falta configurar el usuario maestro: agrega ALERTAS_ADMIN_USUARIO y ALERTAS_ADMIN_CLAVE al archivo .env y reinicia la aplicación.');
    }
}).catch(() => { /* se muestra el formulario igual */ });
document.getElementById('usuario').focus();
