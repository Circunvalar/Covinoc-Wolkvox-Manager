package com.covinoc.wolkvox.campanas;

/** Una campaña tal como la describe information.php?api=campaigns. */
public record CampanaWolkvox(String campaignId, String nombre, String tipoWolkvox, String estado,
                             String registros, String skillId, String ultimoUso) {

    public TipoCampana tipo() {
        return TipoCampana.desde(tipoWolkvox);
    }
}
