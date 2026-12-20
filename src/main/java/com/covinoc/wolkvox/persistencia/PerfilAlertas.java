package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Configuración guardada de alertas (reglas, skills y envío a Teams). Cada operación tiene
 * exactamente 3 perfiles (número 1 a 3) y no se pueden crear más.
 */
@Entity
@Table(name = "perfil_alertas")
public class PerfilAlertas extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    public int numero;

    public String nombre;

    /** false mientras no se haya guardado nada en el perfil. */
    public boolean configurado;

    /** JSON con las reglas de estados y métricas. */
    @Column(name = "reglas_json")
    public String reglasJson;

    /** Skills seleccionadas, separadas por salto de línea. */
    public String skills;

    @Column(name = "enviar_teams")
    public boolean enviarTeams;

    @Column(name = "actualizado_en")
    public LocalDateTime actualizadoEn;

    @Column(name = "actualizado_por")
    public String actualizadoPor;

    public static List<PerfilAlertas> deOperacion(long operacionId) {
        return list("operacionId = ?1 order by numero", operacionId);
    }

    public static PerfilAlertas buscar(long operacionId, int numero) {
        return find("operacionId = ?1 and numero = ?2", operacionId, numero).firstResult();
    }
}
