package com.alertas.wolkvox.persistencia;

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

/** Skill de un agente encontrada en la API de Wolkvox. */
@Entity
@Table(name = "skill_agente")
public class SkillAgente extends PanacheEntityBase {

    /** Cómo se encontró la skill. */
    public enum Origen {
        /** Consulta de las skills de cada agente de la planta. */
        API_AGENTE,
        /** Alguien escribió la skill y se buscaron sus agentes. */
        BUSQUEDA
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Column(name = "id_agente")
    public String idAgente;

    public String skill;

    @Column(name = "skill_normalizada")
    public String skillNormalizada;

    @Enumerated(EnumType.STRING)
    public Origen origen;

    public LocalDateTime actualizado;

    public static List<SkillAgente> deOperacion(long operacionId) {
        return list("operacionId", operacionId);
    }
}
