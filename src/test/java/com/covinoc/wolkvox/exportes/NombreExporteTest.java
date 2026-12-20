package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.campanas.TipoCampana;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** RF-EXP-04 a RF-EXP-07: <ID campaña>-<tipo>-<nombre campaña>-<ddMMaaaa>.xlsx */
class NombreExporteTest {

    private static final LocalDate HOY = LocalDate.of(2026, 12, 20);

    @Test
    void campanaPreview() {
        assertEquals("1021-preview-Cobranza Norte-20122026.xlsx",
                NombreExporte.generar("1021", TipoCampana.PREVIEW, "Cobranza Norte", HOY));
    }

    @Test
    void campanaPredictiva() {
        assertEquals("1034-predictive-Recaudo Sur-20122026.xlsx",
                NombreExporte.generar("1034", TipoCampana.PREDICTIVE, "Recaudo Sur", HOY));
    }

    @Test
    void diaYMesConCeros() {
        assertEquals("7-preview-X-02082026.xlsx", NombreExporte.generar("7", TipoCampana.PREVIEW, "X", LocalDate.of(2026, 8, 2)));
    }

    @Test
    void caracteresNoPermitidosEnWindowsSeReemplazan() {
        assertEquals("5-preview-Mora_30_60 _A_ _B_-20122026.xlsx",
                NombreExporte.generar("5", TipoCampana.PREVIEW, "Mora/30:60 \"A\" <B>", HOY));
        assertEquals("5-preview-a_b_c_d_e-20122026.xlsx", NombreExporte.generar("5", TipoCampana.PREVIEW, "a\\b*c?d|e", HOY));
    }

    @Test
    void nombreVacioOConEspaciosAlRededor() {
        assertEquals("5-preview-sin nombre-20122026.xlsx", NombreExporte.generar("5", TipoCampana.PREVIEW, "  ", HOY));
        assertEquals("5-preview-Ventas-20122026.xlsx", NombreExporte.generar("5", TipoCampana.PREVIEW, "  Ventas ", HOY));
    }

    @Test
    void tipoDesdeElTextoDeWolkvox() {
        assertEquals(TipoCampana.PREVIEW, TipoCampana.desde("Preview"));
        assertEquals(TipoCampana.PREVIEW, TipoCampana.desde("preview"));
        assertEquals(TipoCampana.PREDICTIVE, TipoCampana.desde("Predictive"));
        assertEquals(TipoCampana.PREDICTIVE, TipoCampana.desde("predictiva"));
        assertEquals(TipoCampana.PREDICTIVE, TipoCampana.desde("Progressive"));
    }
}
