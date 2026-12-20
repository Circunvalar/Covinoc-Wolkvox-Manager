package com.alertas.wolkvox.seguridad;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

/**
 * Registro de quién hace cada cambio (operaciones, reglas, planta activa, tarjetas, reportes manuales).
 * Se escribe en el log con la categoría "auditoria"; nunca incluye tokens ni enlaces.
 */
@ApplicationScoped
public class Auditoria {

    public static final String SISTEMA = "sistema";
    public static final String LOCAL = "local (sin inicio de sesión)";
    private static final Logger LOG = Logger.getLogger("auditoria");

    @Inject
    Instance<SecurityIdentity> identidad;

    /** Correo del usuario que hizo la petición; "sistema" para los reportes automáticos. */
    public String usuario() {
        if (!Arc.container().requestContext().isActive() || !identidad.isResolvable()) {
            return SISTEMA;
        }
        SecurityIdentity id = identidad.get();
        return id == null || id.isAnonymous() ? LOCAL : id.getPrincipal().getName();
    }

    public void registrar(String accion, String detalle) {
        LOG.infof("usuario=%s accion=%s %s", usuario(), accion, detalle);
    }
}
