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

/** Desconexión de más del umbral: crea un aviso que un analista revisa (RF-ALE-25, RF-ALE-26). */
@Entity
@Table(name = "desconexion")
public class Desconexion extends PanacheEntityBase {

    public enum Estado {
        /** En revisión: esperando que un analista decida. Mientras tanto no se notifica. */
        PENDIENTE,
        /** El analista aprobó la excepción: no se notifica más en el día. */
        APROBADA,
        /** El analista denegó la excepción: se notifica en cada reporte mientras siga desconectado. */
        DENEGADA
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    public LocalDate fecha;

    @Column(name = "agente_id")
    public String agenteId;

    @Column(name = "agente_nombre")
    public String agenteNombre;

    public String coordinador;

    /** Hora en que salió (logout en Wolkvox). */
    public LocalDateTime desde;

    @Column(name = "detectada_en")
    public LocalDateTime detectadaEn;

    @Column(name = "minutos_detectada")
    public int minutosDetectada;

    @Enumerated(EnumType.STRING)
    public Estado estado;

    @Column(name = "decidida_por")
    public String decididaPor;

    @Column(name = "decidida_en")
    public LocalDateTime decididaEn;

    public String motivo;

    public static List<Desconexion> delDia(long operacionId, LocalDate fecha) {
        return list("operacionId = ?1 and fecha = ?2 order by desde desc, id desc", operacionId, fecha);
    }

    public static List<Desconexion> pendientes() {
        return list("estado = ?1 order by desde", Estado.PENDIENTE);
    }
}
