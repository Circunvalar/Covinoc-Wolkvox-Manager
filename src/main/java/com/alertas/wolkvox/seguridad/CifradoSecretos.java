package com.alertas.wolkvox.seguridad;

import com.alertas.wolkvox.config.ConfigAlertas;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifra los datos sensibles (token de Wolkvox, enlace de Teams) antes de guardarlos en la base
 * de datos, con AES-256-GCM. La clave maestra nunca se guarda en la base de datos: viene de la
 * variable ALERTAS_CLAVE_MAESTRA (o del .env en local).
 * <p>
 * Formato guardado: "v1:" + base64(iv de 12 bytes + texto cifrado + etiqueta). El prefijo de
 * versión permite rotar la clave en el futuro.
 */
@Startup
@ApplicationScoped
public class CifradoSecretos {

    private static final Logger LOG = Logger.getLogger(CifradoSecretos.class);
    private static final String VERSION = "v1:";
    private static final String ALGORITMO = "AES/GCM/NoPadding";
    private static final int BYTES_IV = 12;
    private static final int BITS_ETIQUETA = 128;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    @Inject
    ConfigAlertas config;

    private SecretKey clave;

    @PostConstruct
    void iniciar() {
        String base64 = config.claveMaestra().filter(s -> !s.isBlank()).orElse(null);
        if (base64 == null) {
            if (!config.generarClaveSiFalta()) {
                throw new IllegalStateException("Falta la variable ALERTAS_CLAVE_MAESTRA (clave AES-256 en base64). "
                        + "Genérala una vez y guárdala en el gestor de secretos de la nube.");
            }
            base64 = generarYGuardarEnEnv(Path.of(".env"));
        }
        this.clave = desdeBase64(base64);
    }

    /** Para pruebas y para inicializar con una clave conocida. */
    void usarClave(String base64) {
        this.clave = desdeBase64(base64);
    }

    public String cifrar(String texto) {
        try {
            byte[] iv = new byte[BYTES_IV];
            ALEATORIO.nextBytes(iv);
            Cipher cifrador = Cipher.getInstance(ALGORITMO);
            cifrador.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(BITS_ETIQUETA, iv));
            byte[] cifrado = cifrador.doFinal(texto.getBytes(StandardCharsets.UTF_8));
            return VERSION + Base64.getEncoder().encodeToString(
                    ByteBuffer.allocate(iv.length + cifrado.length).put(iv).put(cifrado).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar el dato sensible", e);
        }
    }

    public String descifrar(String guardado) {
        if (guardado == null || !guardado.startsWith(VERSION)) {
            throw new IllegalStateException("El dato sensible guardado no tiene un formato válido.");
        }
        try {
            byte[] todo = Base64.getDecoder().decode(guardado.substring(VERSION.length()));
            Cipher cifrador = Cipher.getInstance(ALGORITMO);
            cifrador.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(BITS_ETIQUETA, todo, 0, BYTES_IV));
            return new String(cifrador.doFinal(todo, BYTES_IV, todo.length - BYTES_IV), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("No se pudo descifrar un dato sensible. ¿Cambió la clave maestra "
                    + "(ALERTAS_CLAVE_MAESTRA)? Vuelve a escribir el token o el enlace en la operación.", e);
        }
    }

    public static String generarClave() {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static SecretKey desdeBase64(String base64) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("ALERTAS_CLAVE_MAESTRA no es base64 válido.", e);
        }
        if (bytes.length != 32) {
            throw new IllegalStateException("ALERTAS_CLAVE_MAESTRA debe tener 32 bytes (AES-256); tiene " + bytes.length + ".");
        }
        return new SecretKeySpec(bytes, "AES");
    }

    private static String generarYGuardarEnEnv(Path env) {
        String nueva = generarClave();
        String contenido = System.lineSeparator()
                + "# Clave con la que se cifran los tokens y enlaces de Teams. NO la pierdas ni la compartas:" + System.lineSeparator()
                + "# sin ella no se pueden leer los datos sensibles guardados." + System.lineSeparator()
                + "ALERTAS_CLAVE_MAESTRA=" + nueva + System.lineSeparator();
        try {
            Files.writeString(env, contenido, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar la clave maestra en " + env.toAbsolutePath(), e);
        }
        LOG.warnf("Se creó una clave maestra nueva en %s. Haz una copia de seguridad de ese archivo.", env.toAbsolutePath());
        return nueva;
    }
}
