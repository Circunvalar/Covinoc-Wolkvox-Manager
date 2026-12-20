package com.alertas.wolkvox.api;

import com.alertas.wolkvox.seguridad.FiltroPeticionesApi;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * Con el inicio de sesión activo (como en la nube), todo exige sesión salvo el chequeo de salud.
 * En las pruebas no hay servidor de Microsoft: el usuario se simula con @TestSecurity.
 */
@QuarkusTest
@TestProfile(InicioSesionTest.ConInicioDeSesion.class)
class InicioSesionTest {

    public static class ConInicioDeSesion implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "alertas.seguridad.login", "true",
                    // Sin conexión a Entra ID en las pruebas; las rutas siguen protegidas
                    "quarkus.oidc.tenant-enabled", "false");
        }
    }

    @Test
    void sinSesionNoSePuedeUsarNada() {
        given().get("/api/operaciones").then().statusCode(401);
        given().get("/api/sesion").then().statusCode(401);
        given().get("/").then().statusCode(401);
        given().get("/js/app.js").then().statusCode(401);
        given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON)
                .body(Map.of("nombre", "X")).post("/api/operaciones").then().statusCode(401);
    }

    @Test
    void elChequeoDeSaludQuedaLibreParaElBalanceador() {
        given().get("/q/health").then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "ana.gomez@empresa.com")
    void conSesionMuestraElUsuarioYRegistraQuienHaceLosCambios() {
        given().get("/api/sesion").then().statusCode(200)
                .body("loginActivo", equalTo(true))
                .body("usuario", equalTo("ana.gomez@empresa.com"))
                .body("urlSalir", equalTo("/salir"));

        int id = given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON)
                .body(Map.of("nombre", "Soporte Sur", "division", "ACTIVITY", "vehiculo", "SOPORTE", "servidorWolkvox", "0042", "token", "token-falso"))
                .post("/api/operaciones")
                .then().statusCode(201)
                .body("actualizadaPor", equalTo("ana.gomez@empresa.com"))
                .extract().path("id");

        given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR)
                .delete("/api/operaciones/" + id).then().statusCode(204);
    }

    @Test
    @TestSecurity(user = "ana.gomez@empresa.com")
    void conSesionLaProteccionCsrfSigueActiva() {
        given().contentType(ContentType.JSON).body(Map.of("nombre", "X"))
                .post("/api/operaciones").then().statusCode(403);
    }
}
