package com.covinoc.wolkvox.seguridad;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Usuarios del inicio de sesión local.
 * <ul>
 *   <li>El <b>usuario maestro</b> sale del .env (ALERTAS_ADMIN_USUARIO / ALERTAS_ADMIN_CLAVE); no
 *       se guarda en ningún archivo y no se puede borrar ni cambiar desde la página.</li>
 *   <li>Los demás los crea un administrador y se guardan en un archivo JSON con la clave en hash
 *       PBKDF2 (no se usa base de datos).</li>
 * </ul>
 * Los usuarios se mantienen en memoria para validar cada petición sin leer el disco.
 */
@Startup
@ApplicationScoped
public class ServicioUsuarios {

    private static final Logger LOG = Logger.getLogger(ServicioUsuarios.class);
    private static final String FORMATO_USUARIO = "[a-z0-9._@-]{3,60}";

    @Inject
    ConfigAlertas config;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    private RepositorioUsuarios repositorio;
    private final Map<String, Usuario> usuarios = new LinkedHashMap<>();
    private final Map<String, Intentos> intentos = new ConcurrentHashMap<>();
    private volatile Usuario maestro;

    /** Lo que se muestra en la página (sin hash ni sal). */
    public record VistaUsuario(String usuario, String nombre, Rol rol, boolean activo, boolean maestro,
                               boolean debeCambiarClave, LocalDateTime creadoEn, String creadoPor,
                               LocalDateTime ultimoIngreso) {
    }

    public record NuevoUsuario(String usuario, String nombre, Rol rol, String clave) {
    }

    public record CambioUsuario(String nombre, Rol rol, Boolean activo) {
    }

    private static final class Intentos {
        int fallidos;
        Instant bloqueadoHasta = Instant.EPOCH;
    }

    @PostConstruct
    void iniciar() {
        repositorio = new RepositorioUsuarios(Path.of(config.seguridad().archivoUsuarios()));
        if (!activo()) {
            return;
        }
        cargarMaestro();
        synchronized (usuarios) {
            for (Usuario u : repositorio.leer()) {
                usuarios.put(clave(u.usuario()), u);
            }
        }
        LOG.infof("Inicio de sesión local activo: usuario maestro %s y %d usuario(s) en %s",
                maestro == null ? "(sin configurar)" : maestro.usuario(), usuarios.size(),
                repositorio.archivo().toAbsolutePath());
    }

    /** Inicio de sesión propio activo (y no el de Microsoft). */
    public boolean activo() {
        return config.seguridad().loginLocal() && !config.seguridad().login();
    }

    public boolean maestroConfigurado() {
        return maestro != null;
    }

    private void cargarMaestro() {
        Optional<String> usuario = config.admin().usuario().map(String::trim).filter(s -> !s.isEmpty());
        Optional<String> clave = config.admin().clave().filter(s -> !s.isBlank());
        if (usuario.isEmpty() || clave.isEmpty()) {
            LOG.error("Falta el usuario maestro: agrega ALERTAS_ADMIN_USUARIO y ALERTAS_ADMIN_CLAVE al archivo .env "
                    + "y reinicia la aplicación. Mientras tanto nadie puede iniciar sesión.");
            return;
        }
        String error = Contrasenas.validarFortaleza(clave.get().toCharArray());
        if (error != null) {
            LOG.warnf("La clave del usuario maestro (ALERTAS_ADMIN_CLAVE) es débil: %s", error);
        }
        Contrasenas.Hash h = Contrasenas.generar(clave.get().toCharArray());
        maestro = new Usuario(clave(usuario.get()), config.admin().nombre(), Rol.ADMIN, h.hash(), h.sal(),
                h.iteraciones(), true, false, true, null, ".env", null);
    }

    // =====================================================================
    // Inicio de sesión
    // =====================================================================

    /** Valida usuario y clave. Después de varios intentos fallidos bloquea el usuario unos minutos. */
    public Optional<Usuario> autenticar(String usuario, String clave) {
        String id = clave(usuario);
        if (id.isEmpty() || clave == null || clave.isEmpty()) {
            return Optional.empty();
        }
        Intentos registro = intentos.computeIfAbsent(id, k -> new Intentos());
        synchronized (registro) {
            if (registro.bloqueadoHasta.isAfter(reloj.instant())) {
                throw new ValidacionException("Demasiados intentos fallidos. Espera unos minutos y vuelve a intentarlo.");
            }
        }
        Optional<Usuario> encontrado = buscar(id).filter(Usuario::activo);
        // Si el usuario no existe igual se calcula un hash, para no revelar por el tiempo de respuesta si existe
        boolean valido = encontrado
                .map(u -> Contrasenas.verificar(clave.toCharArray(), u.hash(), u.sal(), u.iteraciones()))
                .orElseGet(() -> {
                    Contrasenas.generar(clave.toCharArray());
                    return false;
                });
        synchronized (registro) {
            if (!valido) {
                registro.fallidos++;
                if (registro.fallidos >= config.seguridad().intentosMaximos()) {
                    registro.bloqueadoHasta = reloj.instant().plus(Duration.ofMinutes(config.seguridad().minutosBloqueo()));
                    registro.fallidos = 0;
                    LOG.warnf("Usuario %s bloqueado %d minutos por intentos fallidos", id, config.seguridad().minutosBloqueo());
                }
                return Optional.empty();
            }
            intentos.remove(id);
        }
        Usuario u = encontrado.get();
        if (!u.maestro()) {
            u = guardarUno(u.conIngreso(LocalDateTime.now(reloj)));
        }
        return Optional.of(u);
    }

    /** Usuario activo (para validar la sesión en cada petición). */
    public Optional<Usuario> buscarActivo(String usuario) {
        return buscar(clave(usuario)).filter(Usuario::activo);
    }

    private Optional<Usuario> buscar(String id) {
        if (maestro != null && maestro.usuario().equals(id)) {
            return Optional.of(maestro);
        }
        synchronized (usuarios) {
            return Optional.ofNullable(usuarios.get(id));
        }
    }

    // =====================================================================
    // Administración (solo administradores)
    // =====================================================================

    public List<VistaUsuario> listar() {
        List<VistaUsuario> lista = new ArrayList<>();
        if (maestro != null) {
            lista.add(vista(maestro));
        }
        synchronized (usuarios) {
            usuarios.values().stream().sorted(Comparator.comparing(Usuario::usuario)).map(ServicioUsuarios::vista)
                    .forEach(lista::add);
        }
        return lista;
    }

    public VistaUsuario crear(NuevoUsuario datos) {
        if (datos == null) {
            throw new ValidacionException("Faltan los datos del usuario.");
        }
        String id = clave(datos.usuario());
        List<String> errores = new ArrayList<>();
        if (!id.matches(FORMATO_USUARIO)) {
            errores.add("El usuario debe tener de 3 a 60 caracteres: letras sin tildes, números, punto, guion, _ o @.");
        }
        String nombre = nombre(datos.nombre(), errores);
        String errorClave = datos.clave() == null ? "Escribe una clave temporal." : Contrasenas.validarFortaleza(datos.clave().toCharArray());
        if (errorClave != null) {
            errores.add(errorClave);
        }
        if (buscar(id).isPresent()) {
            errores.add("Ya existe el usuario '" + id + "'.");
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        Contrasenas.Hash h = Contrasenas.generar(datos.clave().toCharArray());
        Usuario u = new Usuario(id, nombre, datos.rol() == null ? Rol.OPERADOR : datos.rol(), h.hash(), h.sal(),
                h.iteraciones(), true, true, false, LocalDateTime.now(reloj), auditoria.usuario(), null);
        synchronized (usuarios) {
            usuarios.put(id, u);
            persistir();
        }
        auditoria.registrar("crear-usuario", "usuario=" + id + " rol=" + u.rol());
        return vista(u);
    }

    public VistaUsuario actualizar(String usuario, CambioUsuario cambio) {
        Usuario u = editable(usuario);
        if (cambio == null) {
            throw new ValidacionException("Faltan los datos del usuario.");
        }
        List<String> errores = new ArrayList<>();
        String nombre = cambio.nombre() == null ? u.nombre() : nombre(cambio.nombre(), errores);
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        boolean activo = cambio.activo() == null ? u.activo() : cambio.activo();
        if (u.usuario().equals(auditoria.usuario()) && (!activo || cambio.rol() == Rol.OPERADOR)) {
            throw new ValidacionException("No puedes desactivarte ni quitarte el rol de administrador a ti mismo.");
        }
        Usuario nuevo = guardarUno(u.conDatos(nombre, cambio.rol() == null ? u.rol() : cambio.rol(), activo));
        auditoria.registrar("editar-usuario", "usuario=" + u.usuario() + " rol=" + nuevo.rol() + " activo=" + nuevo.activo());
        return vista(nuevo);
    }

    /** Un administrador pone una clave temporal; el usuario debe cambiarla al entrar. */
    public VistaUsuario restablecerClave(String usuario, String claveTemporal) {
        Usuario u = editable(usuario);
        String error = claveTemporal == null ? "Escribe la clave temporal." : Contrasenas.validarFortaleza(claveTemporal.toCharArray());
        if (error != null) {
            throw new ValidacionException(error);
        }
        Usuario nuevo = guardarUno(u.conClave(Contrasenas.generar(claveTemporal.toCharArray()), true));
        intentos.remove(u.usuario());
        auditoria.registrar("restablecer-clave", "usuario=" + u.usuario());
        return vista(nuevo);
    }

    public void eliminar(String usuario) {
        Usuario u = editable(usuario);
        if (u.usuario().equals(auditoria.usuario())) {
            throw new ValidacionException("No puedes eliminar tu propio usuario.");
        }
        synchronized (usuarios) {
            usuarios.remove(u.usuario());
            persistir();
        }
        auditoria.registrar("eliminar-usuario", "usuario=" + u.usuario());
    }

    /** El usuario cambia su propia clave (el maestro la cambia en el .env). */
    public Usuario cambiarPropiaClave(String usuario, String actual, String nueva) {
        Usuario u = buscarActivo(usuario).orElseThrow(() -> new NoEncontradoException("El usuario no existe."));
        if (u.maestro()) {
            throw new ValidacionException("La clave del usuario maestro se cambia en el archivo .env (ALERTAS_ADMIN_CLAVE).");
        }
        if (actual == null || !Contrasenas.verificar(actual.toCharArray(), u.hash(), u.sal(), u.iteraciones())) {
            throw new ValidacionException("La clave actual no es correcta.");
        }
        String error = nueva == null ? "Escribe la clave nueva." : Contrasenas.validarFortaleza(nueva.toCharArray());
        if (error != null) {
            throw new ValidacionException(error);
        }
        if (nueva.equals(actual)) {
            throw new ValidacionException("La clave nueva debe ser distinta a la actual.");
        }
        Usuario nuevo = guardarUno(u.conClave(Contrasenas.generar(nueva.toCharArray()), false));
        auditoria.registrar("cambiar-clave", "usuario=" + u.usuario());
        return nuevo;
    }

    private Usuario editable(String usuario) {
        String id = clave(usuario);
        if (maestro != null && maestro.usuario().equals(id)) {
            throw new ValidacionException("El usuario maestro se configura en el archivo .env y no se puede cambiar desde la página.");
        }
        synchronized (usuarios) {
            Usuario u = usuarios.get(id);
            if (u == null) {
                throw new NoEncontradoException("No existe el usuario '" + id + "'.");
            }
            return u;
        }
    }

    private Usuario guardarUno(Usuario u) {
        synchronized (usuarios) {
            usuarios.put(u.usuario(), u);
            persistir();
        }
        return u;
    }

    private void persistir() {
        repositorio.guardar(new ArrayList<>(usuarios.values()));
    }

    private static String nombre(String nombre, List<String> errores) {
        String n = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (n.isEmpty() || n.length() > 100) {
            errores.add("Escribe el nombre de la persona (máximo 100 caracteres).");
        }
        return n;
    }

    private static String clave(String usuario) {
        return usuario == null ? "" : usuario.trim().toLowerCase(Locale.ROOT);
    }

    private static VistaUsuario vista(Usuario u) {
        return new VistaUsuario(u.usuario(), u.nombre(), u.rol(), u.activo(), u.maestro(), u.debeCambiarClave(),
                u.creadoEn(), u.creadoPor(), u.ultimoIngreso());
    }
}
