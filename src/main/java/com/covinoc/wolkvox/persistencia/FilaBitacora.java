package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Una fila de la bitácora del día: base(s) cargadas por la app a una campaña. Sin datos de clientes. */
@Entity
@Table(name = "fila_bitacora")
public class FilaBitacora extends PanacheEntityBase {

    public enum Estado { EN_COLA, CARGANDO, CARGADA, REVISAR, ERROR }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public LocalDate fecha;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Column(name = "campana_id")
    public Long campanaId;

    @Column(name = "campaign_id")
    public String campaignId;

    @Column(name = "nombre_campana")
    public String nombreCampana;

    /** Nombre del .csv sin extensión; si se unieron varias: "A + B". */
    @Column(name = "nombre_lista")
    public String nombreLista;

    @Column(name = "hora_inicio")
    public String horaInicio;

    @Column(name = "hora_final")
    public String horaFinal;

    @Column(name = "registros_cargados")
    public int registrosCargados;

    @Column(name = "total_gestionado")
    public Integer totalGestionado;

    @Column(name = "estrategia_marcacion")
    public String estrategiaMarcacion;

    /** null (aún no), OK o ERROR. PDT se calcula al mostrar. */
    @Column(name = "descarga_informe")
    public String descargaInforme;

    public String troncal;

    public int remarcaciones;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado_cargue")
    public Estado estadoCargue;

    @Column(name = "bloques_confirmados")
    public int bloquesConfirmados;

    @Column(name = "bloques_total")
    public int bloquesTotal;

    public String mensaje;

    public String usuario;

    @Column(name = "creada_en")
    public LocalDateTime creadaEn;

    public static List<FilaBitacora> delDia(LocalDate dia) {
        return list("fecha = ?1 order by horaInicio, id", dia);
    }

    public static List<FilaBitacora> delDia(LocalDate dia, long operacionId) {
        return list("fecha = ?1 and operacionId = ?2 order by horaInicio, id", dia, operacionId);
    }

    public static Optional<FilaBitacora> buscar(LocalDate dia, long campanaId) {
        return find("fecha = ?1 and campanaId = ?2 order by id", dia, campanaId).firstResultOptional();
    }

    public static List<FilaBitacora> enEstado(Estado... estados) {
        return list("estadoCargue in ?1", List.of(estados));
    }
}
