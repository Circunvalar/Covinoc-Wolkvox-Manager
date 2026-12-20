package com.alertas.wolkvox.persistencia;

import com.alertas.wolkvox.dominio.TipoRegla;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.List;

/** Regla de tiempo de una operación: un estado (o métrica) y su tiempo límite. */
@Entity
@Table(name = "regla")
public class Regla extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "operacion_id")
    public Long operacionId;

    @Enumerated(EnumType.STRING)
    public TipoRegla tipo;

    public String nombre;

    @Column(name = "nombre_normalizado")
    public String nombreNormalizado;

    @Column(name = "limite_segundos")
    public long limiteSegundos;

    public boolean activa;

    public String notas;

    public int orden;

    public static List<Regla> deOperacion(long operacionId) {
        return list("operacionId = ?1 order by tipo, orden", operacionId);
    }
}
