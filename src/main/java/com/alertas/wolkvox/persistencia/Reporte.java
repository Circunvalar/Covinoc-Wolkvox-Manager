package com.alertas.wolkvox.persistencia;

import com.alertas.wolkvox.dominio.OrigenReporte;
import com.alertas.wolkvox.dominio.ResultadoReporte;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Historial: un reporte ejecutado, con su Excel. */
@Entity
@Table(name = "reporte")
public class Reporte extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Enumerated(EnumType.STRING)
    public OrigenReporte origen;

    /** Quién pidió el reporte manual ("sistema" si es automático). */
    @Column(name = "solicitado_por")
    public String solicitadoPor;

    @Enumerated(EnumType.STRING)
    public ResultadoReporte.Estado estado;

    public LocalDateTime inicio;

    @Column(name = "duracion_ms")
    public long duracionMs;

    public int agentes;

    public int alertas;

    /** Canales por los que se envió, separados por coma. */
    public String notificaciones;

    /** Uno por línea. */
    public String problemas;

    /** Uno por línea. */
    public String advertencias;

    @Column(name = "motivo_error")
    public String motivoError;

    @Column(name = "excel_nombre")
    public String excelNombre;

    /** El Excel generado. Se carga solo cuando se descarga. */
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "excel_contenido")
    public byte[] excelContenido;
}
