package com.covinoc.wolkvox.campanas;

import java.util.Locale;

/**
 * Tipo de campaña de Wolkvox, con el texto con el que Wolkvox empieza el nombre de su exporte.
 * Lo que no es preview se exporta como "predictive" (así lo nombra Wolkvox en las predictivas).
 */
public enum TipoCampana {
    PREVIEW("preview"),
    PREDICTIVE("predictive");

    private final String textoArchivo;

    TipoCampana(String textoArchivo) {
        this.textoArchivo = textoArchivo;
    }

    public String textoArchivo() {
        return textoArchivo;
    }

    /** Tipo a partir de type_campaign de Wolkvox. */
    public static TipoCampana desde(String typeCampaign) {
        String t = typeCampaign == null ? "" : typeCampaign.toLowerCase(Locale.ROOT);
        return t.contains("preview") ? PREVIEW : PREDICTIVE;
    }
}
