package com.alertas.wolkvox.seguridad;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/** Hash de claves con PBKDF2-HMAC-SHA256 y sal aleatoria (solo JDK, sin librerías extra). */
public final class Contrasenas {

    public static final int ITERACIONES = 210_000;
    private static final int LARGO_BITS = 256;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    public record Hash(String hash, String sal, int iteraciones) {
        @Override
        public String toString() {
            return "Hash[***]";
        }
    }

    private Contrasenas() {
    }

    public static Hash generar(char[] clave) {
        byte[] sal = new byte[16];
        ALEATORIO.nextBytes(sal);
        return new Hash(b64(derivar(clave, sal, ITERACIONES)), b64(sal), ITERACIONES);
    }

    /** Compara en tiempo constante. */
    public static boolean verificar(char[] clave, String hash, String sal, int iteraciones) {
        if (hash == null || sal == null || iteraciones <= 0) {
            return false;
        }
        byte[] esperado = Base64.getDecoder().decode(hash);
        byte[] calculado = derivar(clave, Base64.getDecoder().decode(sal), iteraciones);
        return MessageDigest.isEqual(esperado, calculado);
    }

    /** Compara dos textos en tiempo constante (para la clave del usuario maestro del .env). */
    public static boolean igualesTiempoConstante(char[] a, String b) {
        byte[] x = new String(a).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] y = b.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return MessageDigest.isEqual(x, y);
    }

    /** Reglas mínimas: 8 caracteres, al menos una letra y un número. */
    public static String validarFortaleza(char[] clave) {
        String s = new String(clave);
        if (s.length() < 8) {
            return "La clave debe tener al menos 8 caracteres.";
        }
        if (!s.matches(".*\\p{L}.*") || !s.matches(".*\\d.*")) {
            return "La clave debe tener letras y números.";
        }
        return null;
    }

    private static byte[] derivar(char[] clave, byte[] sal, int iteraciones) {
        PBEKeySpec spec = new PBEKeySpec(clave, sal, iteraciones, LARGO_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 no disponible en esta JVM", e);
        } finally {
            spec.clearPassword();
        }
    }

    private static String b64(byte[] b) {
        String s = Base64.getEncoder().encodeToString(b);
        Arrays.fill(b, (byte) 0);
        return s;
    }
}
