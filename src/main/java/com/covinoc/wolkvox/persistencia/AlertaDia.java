package com.covinoc.wolkvox.persistencia;

import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.dominio.TipoRegla;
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

/** Una alerta de un corte, guardada para el acumulado del día. */
@Entity
@Table(name = "alerta_dia")
public class AlertaDia extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    public LocalDate fecha;

    /** Hora del corte (inicio del reporte). */
    public LocalDateTime momento;

    @Column(name = "reporte_id")
    public Long reporteId;

    @Enumerated(EnumType.STRING)
    public OrigenReporte origen;

    /** Perfil de alertas activo en ese corte. */
    public String perfil;

    /** Skills por las que se reportó, separadas por coma. */
    public String skills;

    @Column(name = "id_agente")
    public String idAgente;

    public String agente;

    public String estado;

    @Enumerated(EnumType.STRING)
    public TipoRegla tipo;

    public String regla;

    @Column(name = "valor_seg")
    public long valorSeg;

    @Column(name = "umbral_seg")
    public long umbralSeg;

    public String coordinador;

    @Column(name = "correo_coordinador")
    public String correoCoordinador;

    public static List<AlertaDia> delDia(long operacionId, LocalDate fecha) {
        return list("operacionId = ?1 and fecha = ?2 order by momento, id", operacionId, fecha);
    }
}
