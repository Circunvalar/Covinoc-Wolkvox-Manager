package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.covinoc.wolkvox.seguridad.SesionesLocales;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Inicio de sesión local: usuario maestro del .env y usuarios guardados en un archivo JSON.
 */
@QuarkusTest
@TestProfile(LoginLocalTest.ConLoginLocal.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LoginLocalTest {

    static final Path ARCHIVO = Path.of("target", "pruebas-usuarios", "usuarios.json");
    private static String sesionMaestro;

    public static class ConLoginLocal implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            try {
                Files.deleteIfExists(ARCHIVO);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return Map.of(
                    "alertas.seguridad.login-local", "true",
                    "alertas.seguridad.archivo-usuarios", ARCHIVO.toString(),
                    "alertas.seguridad.intentos-maximos", "3",
                    "alertas.admin.usuario", "Maestro",
                    "alertas.admin.clave", "clave-maestra-123");
        }
    }

    private static RequestSpecification pagina() {
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON);
    }

    private static Response entrar(String usuario, String clave) {
        return pagina().body(Map.of("usuario", usuario, "clave", clave)).post("/api/acceso/entrar");
    }

    @Test
    @Order(1)
    void sinSesionRedirigeAlLoginYLaApiResponde401() {
        given().redirects().follow(false).get("/").then().statusCode(302)
                .header("Location", equalTo("/login.html"));
        given().get("/api/operaciones").then().statusCode(401);
        // La página de inicio de sesión y sus archivos se abren sin sesión
        String login = given().get("/login.html").then().statusCode(200).extract().asString();
        java.util.regex.Matcher script = java.util.regex.Pattern.compile("src=\"(/assets/login-[^\"]+\\.js)\"").matcher(login);
        org.junit.jupiter.api.Assertions.assertTrue(script.find(), "login.html debe cargar su script compilado: " + login);
        given().get(script.group(1)).then().statusCode(200);
        given().get("/tema-inicial.js").then().statusCode(200);
        given().get("/img/icono.svg").then().statusCode(200);
        // La página principal sí exige sesión
        given().redirects().follow(false).get("/index.html").then().statusCode(302);
        given().get("/api/acceso/estado").then().statusCode(200)
                .body("activo", equalTo(true)).body("maestroConfigurado", equalTo(true));
    }

    @Test
    @Order(2)
    void elMaestroEntraConLasCredencialesDelEnv() {
        entrar("maestro", "otra-clave-999").then().statusCode(400).body("mensaje", equalTo("Usuario o clave incorrectos."));
        Response r = entrar("MAESTRO", "clave-maestra-123");
        r.then().statusCode(200).body("debeCambiarClave", equalTo(false));
        sesionMaestro = r.getCookie(SesionesLocales.COOKIE);
        String cabecera = r.getHeader("Set-Cookie");
        assertTrue(cabecera.contains("HttpOnly") && cabecera.contains("SameSite=Strict"), cabecera);

        given().cookie(SesionesLocales.COOKIE, sesionMaestro).get("/api/sesion").then().statusCode(200)
                .body("usuario", equalTo("maestro")).body("esAdmin", equalTo(true)).body("maestro", equalTo(true));
        given().cookie(SesionesLocales.COOKIE, sesionMaestro).get("/api/operaciones").then().statusCode(200);
        given().cookie(SesionesLocales.COOKIE, sesionMaestro + "x").get("/api/operaciones").then().statusCode(401);
    }

    @Test
    @Order(3)
    void elMaestroCreaUnUsuarioQueDebeCambiarSuClave() throws Exception {
        pagina().cookie(SesionesLocales.COOKIE, sesionMaestro)
                .body(Map.of("usuario", "ana.gomez", "nombre", "Ana Gómez", "rol", "OPERADOR", "clave", "temporal123"))
                .post("/api/usuarios").then().statusCode(201).body("debeCambiarClave", equalTo(true));

        String archivo = Files.readString(ARCHIVO);
        assertTrue(archivo.contains("ana.gomez"));
        assertFalse(archivo.contains("temporal123"), "la clave nunca se guarda en texto plano");
        assertFalse(archivo.contains("clave-maestra-123"), "el maestro no se guarda en el archivo");

        String ana = entrar("ana.gomez", "temporal123").then().statusCode(200)
                .body("debeCambiarClave", equalTo(true)).extract().cookie(SesionesLocales.COOKIE);
        given().cookie(SesionesLocales.COOKIE, ana).get("/api/operaciones").then().statusCode(403);
        // Un operador no administra usuarios
        given().cookie(SesionesLocales.COOKIE, ana).get("/api/usuarios").then().statusCode(403);

        String nueva = pagina().cookie(SesionesLocales.COOKIE, ana)
                .body(Map.of("actual", "temporal123", "nueva", "MiClaveNueva2026"))
                .post("/api/acceso/clave").then().statusCode(200).extract().cookie(SesionesLocales.COOKIE);
        given().cookie(SesionesLocales.COOKIE, ana).get("/api/sesion").then().statusCode(401);
        given().cookie(SesionesLocales.COOKIE, nueva).get("/api/operaciones").then().statusCode(200);
        given().cookie(SesionesLocales.COOKIE, nueva).get("/api/usuarios").then().statusCode(403);
    }

    @Test
    @Order(4)
    void desactivarUnUsuarioCierraSuSesionYSeBloqueaPorIntentos() {
        String ana = entrar("ana.gomez", "MiClaveNueva2026").then().statusCode(200).extract().cookie(SesionesLocales.COOKIE);
        pagina().cookie(SesionesLocales.COOKIE, sesionMaestro).body(Map.of("activo", false))
                .put("/api/usuarios/ana.gomez").then().statusCode(200).body("activo", equalTo(false));
        given().cookie(SesionesLocales.COOKIE, ana).get("/api/sesion").then().statusCode(401);
        entrar("ana.gomez", "MiClaveNueva2026").then().statusCode(400);

        pagina().cookie(SesionesLocales.COOKIE, sesionMaestro).body(Map.of("activo", true))
                .put("/api/usuarios/ana.gomez").then().statusCode(200);
        for (int i = 0; i < 3; i++) {
            entrar("ana.gomez", "mala-clave-1").then().statusCode(400);
        }
        entrar("ana.gomez", "MiClaveNueva2026").then().statusCode(400)
                .body("mensaje", equalTo("Demasiados intentos fallidos. Espera unos minutos y vuelve a intentarlo."));
    }

    @Test
    @Order(5)
    void elMaestroNoSePuedeEditarDesdeLaPagina() {
        pagina().cookie(SesionesLocales.COOKIE, sesionMaestro).body(Map.of("activo", false))
                .put("/api/usuarios/maestro").then().statusCode(400);
        given().cookie(SesionesLocales.COOKIE, sesionMaestro).get("/api/usuarios").then().statusCode(200)
                .body("usuario", hasItem("maestro")).body("usuario", hasItem("ana.gomez"))
                .body("[0]", not(hasItem("hash")));
        pagina().cookie(SesionesLocales.COOKIE, sesionMaestro).post("/api/acceso/salir").then().statusCode(204)
                .header("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0"));
    }
}
