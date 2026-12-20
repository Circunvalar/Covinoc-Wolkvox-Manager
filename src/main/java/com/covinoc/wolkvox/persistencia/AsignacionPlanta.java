package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.List;

/** Fila del planta activa cargada: agente y su coordinador. */
@Entity
@Table(name = "asignacion_planta")
public class AsignacionPlanta extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Column(name = "id_agente")
    public String idAgente;

    @Column(name = "nombre_agente")
    public String nombreAgente;

    @Column(name = "coordinador_nombre")
    public String coordinadorNombre;

    @Column(name = "coordinador_correo")
    public String coordinadorCorreo;

    /** Skills del agente según el archivo de la planta, separadas por coma. */
    public String skills;

    public static List<AsignacionPlanta> deOperacion(long operacionId) {
        return list("operacionId = ?1 order by coordinadorNombre, nombreAgente", operacionId);
    }
}
