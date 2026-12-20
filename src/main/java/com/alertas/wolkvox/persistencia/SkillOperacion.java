package com.alertas.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.List;

/** Skill conocida de una operación; las seleccionadas son el filtro de las alertas. */
@Entity
@Table(name = "skill_operacion")
public class SkillOperacion extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    public String nombre;

    @Column(name = "nombre_normalizado")
    public String nombreNormalizado;

    public boolean seleccionada;

    /** Agentes que tenían la skill la última vez que se consultó. */
    public int agentes;

    @Column(name = "registrada_en")
    public LocalDateTime registradaEn;

    @Column(name = "registrada_por")
    public String registradaPor;

    public static List<SkillOperacion> deOperacion(long operacionId) {
        return list("operacionId = ?1 order by nombre", operacionId);
    }

    public static List<String> seleccionadas(long operacionId) {
        return SkillOperacion.<SkillOperacion>list("operacionId = ?1 and seleccionada = true order by nombre", operacionId)
                .stream().map(s -> s.nombre).toList();
    }

    public static SkillOperacion buscar(long operacionId, String nombreNormalizado) {
        return find("operacionId = ?1 and nombreNormalizado = ?2", operacionId, nombreNormalizado).firstResult();
    }
}
