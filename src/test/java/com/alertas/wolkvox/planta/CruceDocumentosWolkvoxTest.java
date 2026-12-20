package com.alertas.wolkvox.planta;

import com.alertas.wolkvox.error.FuenteDatosException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CruceDocumentosWolkvoxTest {

    private static final List<String> DOC = List.of("agent_dni", "documento");
    private static final List<String> ID = List.of("agent_id", "id");

    @Test
    void cruzaElDocumentoConElIdDelAgente() throws Exception {
        String json = """
                {"code":200,"data":[
                  {"agent_id":"2001","agent_name":"Ana","agent_dni":"1.020.304"},
                  {"agent_id":"2002","agent_name":"Luis","documento":"  0098765 "},
                  {"agent_id":"2003","agent_name":"Sin documento"}]}""";
        CruceDocumentosWolkvox.Cruce c = CruceDocumentosWolkvox.leer(json, DOC, ID, Instant.EPOCH);
        assertEquals(3, c.agentesWolkvox());
        assertEquals("2001", c.porDocumento().get("1020304"));
        assertEquals("2002", c.porDocumento().get("98765"));
        assertEquals(2, c.porDocumento().size());
        assertTrue(c.campos().contains("agent_dni"));
    }

    @Test
    void conVariosUsuariosDelMismoDocumentoGanaElHabilitado() throws Exception {
        String json = """
                {"code":"","error":null,"msg":"2 records were found","data":[
                  {"agent_id":"3001","agent_name":"Ana","agent_dni":"123","agent_status":"","last_use":"","agent_sso":"","enabled":"0"},
                  {"agent_id":"3002","agent_name":"Ana","agent_dni":"123","agent_status":"","last_use":"","agent_sso":"","enabled":"1"}]}""";
        CruceDocumentosWolkvox.Cruce c = CruceDocumentosWolkvox.leer(json, List.of("agent_dni"), List.of("agent_id"), Instant.EPOCH);
        assertEquals("3002", c.porDocumento().get("123"));
    }

    @Test
    void aceptaUnArregloSinEnvoltura() throws Exception {
        CruceDocumentosWolkvox.Cruce c = CruceDocumentosWolkvox.leer("[{\"id\":\"7\",\"agent_dni\":\"55\"}]", DOC, ID, Instant.EPOCH);
        assertEquals("7", c.porDocumento().get("55"));
    }

    @Test
    void errorDeWolkvoxSeExplica() {
        FuenteDatosException e = assertThrows(FuenteDatosException.class,
                () -> CruceDocumentosWolkvox.leer("{\"code\":401,\"msg\":\"token invalido\"}", DOC, ID, Instant.EPOCH));
        assertTrue(e.getMessage().contains("token invalido"));
    }

    @Test
    void normalizaElDocumento() {
        assertEquals("1020304", CruceDocumentosWolkvox.normalizarDocumento("1.020.304"));
        assertEquals("0", CruceDocumentosWolkvox.normalizarDocumento("000"));
        assertEquals("", CruceDocumentosWolkvox.normalizarDocumento(null));
    }
}
