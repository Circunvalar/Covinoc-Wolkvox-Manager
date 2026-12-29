package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.Optional;

/** Observación de una campaña en un día (columna OBSERVACION de la bitácora). */
@Entity
@Table(name = "observacion_campana")
public class ObservacionCampana extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    public LocalDate fecha;

    @Column(name = "campana_id")
    public Long campanaId;

    public String texto;

    public static Optional<ObservacionCampana> de(LocalDate dia, long campanaId) {
        return find("fecha = ?1 and campanaId = ?2", dia, campanaId).firstResultOptional();
    }

    public static String texto(LocalDate dia, long campanaId) {
        return de(dia, campanaId).map(o -> o.texto == null ? "" : o.texto).orElse("");
    }
}
