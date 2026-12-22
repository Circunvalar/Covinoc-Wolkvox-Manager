package com.covinoc.wolkvox.config;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

import java.util.List;
import java.util.Optional;

/** Configuración técnica (application.properties / variables de entorno ALERTAS_*). */
@ConfigMapping(prefix = "alertas")
public interface ConfigAlertas {

    /** Clave AES-256 en base64 para cifrar los datos sensibles (ALERTAS_CLAVE_MAESTRA). */
    Optional<String> claveMaestra();

    /** Solo en local: si falta la clave, crearla y guardarla en .env. */
    @WithDefault("true")
    boolean generarClaveSiFalta();

    /** Solo pruebas: permite Wolkvox/Teams simulados en localhost. */
    @WithDefault("false")
    boolean permitirServiciosLocales();

    @WithDefault("America/Bogota")
    String zonaHoraria();

    Wolkvox wolkvox();

    Teams teams();

    Reportes reportes();

    Seguridad seguridad();

    PlantaBd plantaBd();

    /**
     * Base de datos analítica de la empresa (ALERTAS_PLANTA_BD_*). Solo se lee: cada división
     * (ASSET, ACTIVITY, SEP) tiene su tabla de planta activa en el esquema configurado.
     */
    interface PlantaBd {
        /** jdbc:postgresql://servidor:5432/analitica?sslmode=require */
        Optional<String> url();

        Optional<String> usuario();

        Optional<String> clave();

        /** Esquema donde están las tablas cop_2_1_personal_*. */
        @WithDefault("control_operativo")
        String esquema();

        /** Valores de la columna ESTADO que cuentan como activos (sin importar tildes ni mayúsculas). */
        @WithDefault("ACTIVO")
        List<String> estadosActivos();

        @WithDefault("20")
        int timeoutSegundos();
    }

    /** Archivos Excel locales que se pueden abrir y corregir a mano (carpeta datos/). */
    Archivos archivos();

    interface Archivos {
        /** Correo de cada coordinador (uno por nombre). */
        @WithDefault("datos/coordinadores.xlsx")
        String coordinadores();
    }

    /** Usuario maestro del inicio de sesión local (ALERTAS_ADMIN_USUARIO / ALERTAS_ADMIN_CLAVE en el .env). */
    Admin admin();

    interface Admin {
        Optional<String> usuario();

        Optional<String> clave();

        @WithDefault("Administrador")
        String nombre();
    }

    interface Seguridad {
        /**
         * Inicio de sesión propio: usuario maestro del .env y usuarios guardados en un archivo
         * (sin motor de base de datos).
         */
        @WithDefault("true")
        boolean loginLocal();

        /** Archivo JSON donde se guardan los usuarios (con la clave cifrada con PBKDF2). */
        @WithDefault("datos/usuarios.json")
        String archivoUsuarios();

        /** Horas que dura una sesión antes de pedir la clave otra vez. */
        @WithDefault("10")
        int horasSesion();

        /** Intentos fallidos seguidos antes de bloquear el usuario unos minutos. */
        @WithDefault("5")
        int intentosMaximos();

        @WithDefault("10")
        int minutosBloqueo();
    }

    interface Wolkvox {
        /** {servidor} se reemplaza por el servidor de cada operación. */
        @WithDefault("https://wv{servidor}.wolkvox.com/api/v2/real_time.php?api=agents")
        String url();

        @WithDefault("60")
        int timeoutSegundos();

        /** Dirección base de la API v2 de Wolkvox ({servidor}); de aquí salen campañas y exportes. */
        @WithDefault("https://wv{servidor}.wolkvox.com/api/v2/")
        String urlApi();

        @WithDefault("time_state_now")
        String campoTiempoEstado();

        /** Formato de date_ini y date_end en los reportes de Wolkvox (reports_manager.php). */
        @WithDefault("yyyyMMddHHmmss")
        String formatoFechaReportes();

        /** Minutos desconectado a partir de los cuales se crea un aviso para revisar. */
        @WithDefault("30")
        int minutosDesconexion();

        /** Margen de error: desconexiones de menos de estos minutos no se notifican (reinicios o fallos cortos). */
        @WithDefault("3")
        int minutosToleranciaDesconexion();

        /**
         * URL para consultar las skills de un agente ({servidor}, {agente}). Vacía = no se consulta.
         * Depende de la API habilitada en Wolkvox, por eso no tiene valor por defecto.
         */
        Optional<String> urlSkillsAgente();

        /** URL para consultar los agentes de una skill ({servidor}, {skill}). Vacía = no se consulta. */
        Optional<String> urlSkillsSkill();

        /** Campo del JSON de tiempo real que trae las skills del agente (si Wolkvox lo envía). */
        @WithDefault("skills")
        String campoSkillsTiempoReal();

        /** Campos donde puede venir el nombre de la skill en las respuestas de Wolkvox. */
        @WithDefault("skill_name,skill,name,nombre")
        List<String> camposNombreSkill();

        /** Campos donde puede venir el ID del agente en las respuestas de skills. */
        @WithDefault("agent_id,id_agente,agent,id")
        List<String> camposAgenteSkill();

        /**
         * URL de la API de Wolkvox que lista los agentes con su documento ({servidor}). Se usa para
         * saber la extensión de Wolkvox de las personas de ACTIVITY y SEP, que se cruzan por DOCUMENTO.
         */
        @WithDefault("https://wv{servidor}.wolkvox.com/api/v2/information.php?api=agents")
        Optional<String> urlInfoAgentes();

        /** Campos donde puede venir el documento del agente en esa respuesta. */
        @WithDefault("agent_dni")
        List<String> camposDocumentoAgente();

        /** Campos donde puede venir el ID (extensión) del agente en esa respuesta. */
        @WithDefault("agent_id")
        List<String> camposIdAgente();

        /** Minutos que se guarda en memoria el cruce documento → extensión antes de consultarlo otra vez. */
        @WithDefault("60")
        int minutosCacheCruce();

        /** Pausa entre consultas de skills de agentes, para no saturar Wolkvox. */
        @WithDefault("150")
        int pausaSkillsMs();
    }

    interface Teams {
        @WithDefault("30")
        int timeoutSegundos();

        /** Dominios a los que se permite enviar las alertas. */
        List<String> dominiosPermitidos();
    }

    interface Reportes {
        @WithDefault("30")
        int diasRetencion();
    }
}
