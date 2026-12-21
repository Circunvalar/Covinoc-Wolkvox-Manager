-- "Reportar" pasó a ser "Denegar excepción": el agente se sigue notificando en cada reporte
UPDATE desconexion SET estado = 'DENEGADA' WHERE estado = 'REPORTADA';
