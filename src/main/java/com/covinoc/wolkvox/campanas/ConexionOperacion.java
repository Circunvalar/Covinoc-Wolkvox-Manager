package com.covinoc.wolkvox.campanas;

import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** Servidor y token (descifrado) de una operación, para consultar Wolkvox. */
@ApplicationScoped
public class ConexionOperacion {

    public record Datos(long id, String nombre, String servidor, String token) {
    }

    @Inject
    CifradoSecretos cifrado;

    public Datos de(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            Operacion op = Operacion.findById(operacionId);
            if (op == null) {
                throw new NoEncontradoException("La operación ya no existe.");
            }
            return new Datos(op.id, op.nombre, op.servidorWolkvox, cifrado.descifrar(op.tokenCifrado));
        });
    }
}
