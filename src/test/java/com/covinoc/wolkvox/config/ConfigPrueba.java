package com.covinoc.wolkvox.config;

import io.smallrye.config.WithDefault;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link ConfigAlertas} para pruebas unitarias sin Quarkus: usa los valores por defecto de las
 * anotaciones y permite cambiar los que hagan falta con su ruta ("wolkvox.url", "permitirServiciosLocales").
 */
public final class ConfigPrueba {

    private ConfigPrueba() {
    }

    public static ConfigAlertas crear(Map<String, Object> valores) {
        return proxy(ConfigAlertas.class, "", valores);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> tipo, String prefijo, Map<String, Object> valores) {
        return (T) Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[]{tipo}, (p, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "toString" -> "ConfigPrueba";
                    case "hashCode" -> System.identityHashCode(p);
                    default -> p == args[0];
                };
            }
            String ruta = prefijo + m.getName();
            if (valores.containsKey(ruta)) {
                Object v = valores.get(ruta);
                return m.getReturnType() == Optional.class && !(v instanceof Optional) ? Optional.ofNullable(v) : v;
            }
            return porDefecto(m, ruta + ".", valores);
        });
    }

    private static Object porDefecto(Method m, String prefijo, Map<String, Object> valores) {
        Class<?> tipo = m.getReturnType();
        WithDefault d = m.getAnnotation(WithDefault.class);
        if (tipo.isInterface() && tipo != List.class && tipo != Optional.class) {
            return proxy(tipo, prefijo, valores);
        }
        if (tipo == Optional.class) {
            return Optional.empty();
        }
        if (d == null) {
            if (tipo == List.class) {
                return List.of();
            }
            return tipo == boolean.class ? false : tipo == int.class ? 0 : null;
        }
        String v = d.value();
        if (tipo == boolean.class) {
            return Boolean.parseBoolean(v);
        }
        if (tipo == int.class) {
            return Integer.parseInt(v);
        }
        if (tipo == List.class && m.getGenericReturnType() instanceof ParameterizedType) {
            return Arrays.stream(v.split(",")).map(String::trim).toList();
        }
        return v;
    }
}
