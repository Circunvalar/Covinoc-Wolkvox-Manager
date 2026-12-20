package com.alertas.wolkvox.persistencia;

import com.alertas.wolkvox.operacion.Division;
import com.alertas.wolkvox.planta.OrigenPlanta;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

/**
 * Una operación (campaña) de Wolkvox con su propio servidor, token, canal de Teams, reglas,
 * planta activa y tarjeta. Los datos sensibles se guardan cifrados.
 */
@Entity
@Table(name = "operacion")
public class Operacion extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public String nombre;

    @Column(name = "nombre_normalizado")
    public String nombreNormalizado;

    public boolean activa;

    @Column(name = "periodicidad_minutos")
    public int periodicidadMinutos;

    @Column(name = "servidor_wolkvox")
    public String servidorWolkvox;

    /** Token de Wolkvox cifrado (nunca en texto plano). */
    @Column(name = "token_cifrado")
    public String tokenCifrado;

    /** Enlace (webhook) de Teams cifrado; null si no hay. */
    @Column(name = "webhook_cifrado")
    public String webhookCifrado;

    @Column(name = "enviar_teams")
    public boolean enviarTeams;

    @Column(name = "incluir_todos_agentes")
    public boolean incluirTodosAgentes;

    @Column(name = "coordinador_defecto_nombre")
    public String coordinadorDefectoNombre;

    @Column(name = "coordinador_defecto_correo")
    public String coordinadorDefectoCorreo;

    /** JSON de {@link com.alertas.wolkvox.tarjeta.PlantillaTarjeta}. */
    @Column(name = "plantilla_tarjeta")
    public String plantillaTarjeta;

    @Column(name = "planta_col_id")
    public String plantaColId;

    @Column(name = "planta_col_nombre")
    public String plantaColNombre;

    @Column(name = "planta_col_coordinador")
    public String plantaColCoordinador;

    @Column(name = "planta_col_correo")
    public String plantaColCorreo;

    @Column(name = "planta_hoja")
    public String plantaHoja;

    @Column(name = "planta_archivo")
    public String plantaArchivo;

    @Column(name = "planta_cargado_en")
    public LocalDateTime plantaCargadoEn;

    /** Columna opcional con las skills del agente en el archivo de la planta activa. */
    @Column(name = "planta_col_skills")
    public String plantaColSkills = "Skills";

    /** De dónde sale la planta activa: {@link OrigenPlanta#ARCHIVO} o {@link OrigenPlanta#BASE_DATOS}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "planta_origen")
    public OrigenPlanta plantaOrigen = OrigenPlanta.ARCHIVO;

    /** División de la empresa (ASSET, ACTIVITY o SEP); null en operaciones creadas antes de existir. */
    @Enumerated(EnumType.STRING)
    @Column(name = "division")
    public Division division;

    /** Valor de VEHICULO en la tabla de la división: qué personas son de esta campaña. */
    @Column(name = "vehiculo")
    public String vehiculo;

    /** Perfil de alertas aplicado (1 a 3), o null si la configuración actual no viene de un perfil. */
    @Column(name = "perfil_activo")
    public Integer perfilActivo;

    /** Avisos de la última carga de la planta activa, uno por línea. */
    @Column(name = "planta_advertencias")
    public String plantaAdvertencias;

    /** Estados que llegaron de Wolkvox en el último reporte, uno por línea. */
    @Column(name = "estados_vistos")
    public String estadosVistos;

    @Column(name = "creada_en")
    public LocalDateTime creadaEn;

    @Column(name = "actualizada_en")
    public LocalDateTime actualizadaEn;

    /** Quién hizo el último cambio. */
    @Column(name = "actualizada_por")
    public String actualizadaPor;

    /** Evita que dos personas sobrescriban cambios al mismo tiempo. */
    @Version
    public long version;

    public static Operacion buscar(long id) {
        return findById(id);
    }
}
