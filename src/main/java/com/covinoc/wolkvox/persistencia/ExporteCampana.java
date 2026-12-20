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

import java.time.LocalDateTime;
import java.util.List;

/** Registro de un exporte pedido (sin el contenido del archivo). */
@Entity
@Table(name = "exporte_campana")
public class ExporteCampana extends PanacheEntityBase {

    public enum Resultado { COMPLETO, INCOMPLETO, ERROR }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Column(name = "campana_id")
    public Long campanaId;

    @Column(name = "campaign_id")
    public String campaignId;

    @Column(name = "nombre_campana")
    public String nombreCampana;

    public String archivo;

    public String usuario;

    @Column(name = "fecha_hora")
    public LocalDateTime fechaHora;

    public Integer registros;

    @Column(name = "total_wolkvox")
    public Integer totalWolkvox;

    @Enumerated(EnumType.STRING)
    public Resultado resultado;

    public String mensaje;

    /** Exportes de la operación desde una hora, del más reciente al más antiguo. */
    public static List<ExporteCampana> desde(long operacionId, LocalDateTime desde) {
        return list("operacionId = ?1 and fechaHora >= ?2 order by fechaHora desc, id desc", operacionId, desde);
    }
}
