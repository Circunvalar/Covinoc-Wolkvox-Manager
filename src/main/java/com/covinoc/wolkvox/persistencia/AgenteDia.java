package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Un agente visto hoy en el tiempo real de los reportes de una operación, y cuántos reportes seguidos lleva sin aparecer. */
@Entity
@Table(name = "agente_dia")
public class AgenteDia extends PanacheEntityBase {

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

    @Column(name = "primera_vez")
    public LocalDateTime primeraVez;

    /** Último reporte en el que apareció conectado (desde ahí se cuenta la desconexión). */
    @Column(name = "ultima_vez")
    public LocalDateTime ultimaVez;

    /** Reportes seguidos sin aparecer en el tiempo real (0 si está conectado). */
    public int ausencias;

    public static List<AgenteDia> delDia(long operacionId, LocalDate fecha) {
        return list("operacionId = ?1 and fecha = ?2", operacionId, fecha);
    }
}
