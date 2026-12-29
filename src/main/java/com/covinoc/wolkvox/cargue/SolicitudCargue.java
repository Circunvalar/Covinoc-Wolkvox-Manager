package com.covinoc.wolkvox.cargue;

/** Una base a cargar: archivo de la carpeta de la operación, campaña y horario de marcación (HH:mm). */
public record SolicitudCargue(String archivo, long campanaId, String horaInicio, String horaFinal) {
}
