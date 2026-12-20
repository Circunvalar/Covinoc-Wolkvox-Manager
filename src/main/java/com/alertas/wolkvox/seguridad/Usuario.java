package com.alertas.wolkvox.seguridad;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/**
 * Usuario del inicio de sesión local, tal como se guarda en el archivo de usuarios. La clave
 * nunca se guarda: solo su hash PBKDF2 con sal.
 *
 * @param maestro          true solo para el usuario del .env (no se guarda en el archivo)
 * @param debeCambiarClave la clave la puso un administrador: se pide cambiarla al entrar
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Usuario(String usuario, String nombre, Rol rol, String hash, String sal, int iteraciones,
                      boolean activo, boolean debeCambiarClave, boolean maestro, LocalDateTime creadoEn,
                      String creadoPor, LocalDateTime ultimoIngreso) {

    public boolean esAdmin() {
        return rol == Rol.ADMIN;
    }

    /** Cambia cuando cambia la clave o el estado: invalida las sesiones abiertas. */
    String sello() {
        String base = (hash == null ? "" : hash) + "|" + activo + "|" + rol;
        return Integer.toHexString(base.hashCode());
    }

    Usuario conClave(Contrasenas.Hash h, boolean debeCambiar) {
        return new Usuario(usuario, nombre, rol, h.hash(), h.sal(), h.iteraciones(), activo, debeCambiar, maestro,
                creadoEn, creadoPor, ultimoIngreso);
    }

    Usuario conDatos(String nuevoNombre, Rol nuevoRol, boolean nuevoActivo) {
        return new Usuario(usuario, nuevoNombre, nuevoRol, hash, sal, iteraciones, nuevoActivo, debeCambiarClave,
                maestro, creadoEn, creadoPor, ultimoIngreso);
    }

    Usuario conIngreso(LocalDateTime momento) {
        return new Usuario(usuario, nombre, rol, hash, sal, iteraciones, activo, debeCambiarClave, maestro, creadoEn,
                creadoPor, momento);
    }

    @Override
    public String toString() {
        return "Usuario[" + usuario + ", " + rol + (activo ? "" : ", inactivo") + "]";
    }
}
