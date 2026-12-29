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

/** Campaña de Wolkvox registrada en una operación (agregada desde la lista de Wolkvox o por su ID). */
@Entity
@Table(name = "campana")
public class Campana extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    /** ID de la campaña en Wolkvox. */
    @Column(name = "campaign_id")
    public String campaignId;

    public String nombre;

    /** type_campaign tal como lo entrega Wolkvox. */
    @Column(name = "tipo_wolkvox")
    public String tipoWolkvox;

    @Column(name = "skill_id")
    public String skillId;

    @Column(name = "consultada_en")
    public LocalDateTime consultadaEn;

    @Column(name = "agregada_por")
    public String agregadaPor;

    @Column(name = "agregada_en")
    public LocalDateTime agregadaEn;

    /** Si entra en el avance preview general de la operación. */
    @Column(name = "en_avance")
    public boolean enAvance;

    /** Cómo se cargó la base preview: DETECTAR, ASIGNADA o FREE. */
    @Column(name = "modo_avance")
    public String modoAvance = "DETECTAR";

    /** Para la bitácora: PREDICTIVA, ROBOT o BLASTER (las preview son siempre PREVIEW). */
    @Column(name = "tipo_marcacion")
    public String tipoMarcacion = "PREDICTIVA";

    /** Día en que se marcó activa para el cierre; es activa solo si es hoy (se reinicia sola). */
    @Column(name = "activa_dia")
    public java.time.LocalDate activaDia;

    public boolean activaEn(java.time.LocalDate dia) {
        return dia.equals(activaDia);
    }

    public static List<Campana> deOperacion(long operacionId) {
        return list("operacionId = ?1 order by nombre, campaignId", operacionId);
    }

    public static Campana buscar(long operacionId, String campaignId) {
        return find("operacionId = ?1 and campaignId = ?2", operacionId, campaignId).firstResult();
    }
}
