package com.covinoc.wolkvox.seguridad;

/** Qué puede hacer un usuario del inicio de sesión local. */
public enum Rol {
    /** Todo, incluido crear y administrar usuarios. */
    ADMIN,
    /** Todo menos administrar usuarios. */
    OPERADOR
}
