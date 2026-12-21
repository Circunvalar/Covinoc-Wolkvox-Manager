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

/** Excepción del día para un agente (RF-ALE-20 a RF-ALE-23). Vale solo en su fecha. */
@Entity
@Table(name = "excepcion_dia")
public class ExcepcionDia extends PanacheEntityBase {

    public enum Tipo {
        /** La regla sigue, pero con otro límite para este agente (p. ej. Pausa 10 min → 120 min). */
        AMPLIAR_LIMITE,
        /** No se alerta una regla para este agente. */
        EXCLUIR_REGLA,
        /** No se alerta ninguna regla de tiempo para este agente. */
        EXCLUIR_TIEMPOS,
        /** No se avisa si el agente se desconecta (p. ej. salió temprano). */
        EXCLUIR_DESCONEXIONES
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

    @Enumerated(EnumType.STRING)
    public Tipo tipo;

    /** Nombre del estado o métrica (AMPLIAR_LIMITE y EXCLUIR_REGLA). */
    public String regla;

    @Column(name = "nuevo_limite_seg")
    public Long nuevoLimiteSeg;

    public String motivo;

    @Column(name = "creada_por")
    public String creadaPor;

    @Column(name = "creada_en")
    public LocalDateTime creadaEn;

    public boolean activa;

    @Column(name = "desactivada_por")
    public String desactivadaPor;

    @Column(name = "desactivada_en")
    public LocalDateTime desactivadaEn;

    /** Si nació de aprobar una desconexión. */
    @Column(name = "desconexion_id")
    public Long desconexionId;

    public static List<ExcepcionDia> delDia(long operacionId, LocalDate fecha) {
        return list("operacionId = ?1 and fecha = ?2 order by creadaEn desc, id desc", operacionId, fecha);
    }
}
