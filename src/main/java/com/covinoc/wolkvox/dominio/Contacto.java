package com.covinoc.wolkvox.dominio;

/** Persona a la que se puede etiquetar en una alerta. El correo puede venir vacío. */
public record Contacto(String nombre, String correo) {

    public Contacto {
        nombre = nombre == null ? "" : nombre.trim();
        correo = correo == null ? "" : correo.trim();
    }

    public boolean tieneCorreo() {
        return !correo.isEmpty();
    }

    public String nombreVisible() {
        return nombre.isEmpty() ? correo : nombre;
    }
}
