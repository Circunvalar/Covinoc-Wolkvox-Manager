package com.covinoc.wolkvox.seguridad;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CifradoSecretosTest {

    private static CifradoSecretos conClave(String clave) {
        CifradoSecretos c = new CifradoSecretos();
        c.usarClave(clave);
        return c;
    }

    @Test
    void cifraYDescifraSinDejarElTextoVisible() {
        CifradoSecretos c = conClave(CifradoSecretos.generarClave());
        String cifrado = c.cifrar("mi-token-secreto");

        assertTrue(cifrado.startsWith("v1:"));
        assertFalse(cifrado.contains("mi-token-secreto"));
        assertNotEquals(cifrado, c.cifrar("mi-token-secreto"), "cada cifrado usa un IV distinto");
        assertEquals("mi-token-secreto", c.descifrar(cifrado));
    }

    @Test
    void otraClaveOTextoAlteradoNoSePuedenLeer() {
        String cifrado = conClave(CifradoSecretos.generarClave()).cifrar("token");
        CifradoSecretos otra = conClave(CifradoSecretos.generarClave());
        assertThrows(IllegalStateException.class, () -> otra.descifrar(cifrado));

        CifradoSecretos misma = conClave(CifradoSecretos.generarClave());
        String bueno = misma.cifrar("token");
        String alterado = bueno.substring(0, bueno.length() - 4) + (bueno.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertThrows(IllegalStateException.class, () -> misma.descifrar(alterado));
    }

    @Test
    void claveConLongitudIncorrectaSeRechaza() {
        assertThrows(IllegalStateException.class, () -> conClave("Y29ydGE="));
    }
}
