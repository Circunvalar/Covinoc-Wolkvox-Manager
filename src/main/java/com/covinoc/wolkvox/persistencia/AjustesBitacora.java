package com.covinoc.wolkvox.persistencia;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Ajustes generales del cargue y la bitácora (una sola fila, id = 1). */
@Entity
@Table(name = "ajustes_bitacora")
public class AjustesBitacora extends PanacheEntityBase {

    public static final int PAUSA_POR_DEFECTO = 30;

    @Id
    public Long id;

    /** Bitácora que se edita a mano (solo se lee). */
    @Column(name = "ruta_manual")
    public String rutaManual;

    /** Carpeta de OneDrive donde la app escribe Bitacora-app.xlsx y Bitacora-consolidada.xlsx. */
    @Column(name = "carpeta_salida")
    public String carpetaSalida;

    /** Carpeta donde el cierre del día deja los exportes. */
    @Column(name = "carpeta_exportes")
    public String carpetaExportes;

    @Column(name = "pausa_segundos")
    public int pausaSegundos = PAUSA_POR_DEFECTO;

    @Column(name = "ultimo_emparejado")
    public LocalDateTime ultimoEmparejado;

    @Column(name = "pendiente_escribir")
    public boolean pendienteEscribir;

    @Column(name = "ultimo_error")
    public String ultimoError;

    /** La fila de ajustes; la crea si no existe. Llamar dentro de una transacción. */
    public static AjustesBitacora actuales() {
        AjustesBitacora a = findById(1L);
        if (a == null) {
            a = new AjustesBitacora();
            a.id = 1L;
            a.persist();
        }
        return a;
    }
}
