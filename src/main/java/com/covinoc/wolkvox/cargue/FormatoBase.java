package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.campanas.TipoCampana;

import java.util.ArrayList;
import java.util.List;

/**
 * Encabezado exacto de una base (.csv) según el tipo de campaña. Las columnas tienen los nombres que
 * pide Wolkvox para insertar registros, salvo {@code recall} (Wolkvox: recall_date) y {@code agent}
 * (Wolkvox: agent_id).
 */
public enum FormatoBase {
    PREDICTIVA(List.of("email", "recall")),
    PREVIEW(List.of("agent"));

    private final List<String> columnas;

    FormatoBase(List<String> finales) {
        List<String> c = new ArrayList<>(List.of("customer_name", "customer_last_name", "id_type", "customer_id", "age",
                "gender", "country", "state", "city", "zone", "address"));
        for (int i = 1; i <= 12; i++) {
            c.add("opt" + i);
        }
        for (int i = 1; i <= 10; i++) {
            c.add("tel" + i);
        }
        c.add("tel_extra");
        c.addAll(finales);
        this.columnas = List.copyOf(c);
    }

    public List<String> columnas() {
        return columnas;
    }

    /**
     * Campos que Wolkvox exige en cada registro (esquema de add_record). Si falta alguno rechaza el
     * registro con "Incomplete fields". La predictiva pide además recall_telephone, que no es columna
     * de la base: se manda en blanco.
     */
    public List<String> camposWolkvox() {
        List<String> c = new ArrayList<>(columnas.stream().map(FormatoBase::campoWolkvox).toList());
        if (this == PREDICTIVA) {
            c.add("recall_telephone");
        }
        return List.copyOf(c);
    }

    /** Nombre del campo en el JSON que se envía a Wolkvox. */
    public static String campoWolkvox(String columna) {
        return switch (columna) {
            case "recall" -> "recall_date";
            case "agent" -> "agent_id";
            default -> columna;
        };
    }

    public static FormatoBase de(TipoCampana tipo) {
        return tipo == TipoCampana.PREVIEW ? PREVIEW : PREDICTIVA;
    }
}
