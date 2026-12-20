-- Quién hizo cada cambio y quién pidió cada reporte manual (auditoría).
ALTER TABLE operacion ADD COLUMN actualizada_por VARCHAR(200);
ALTER TABLE reporte ADD COLUMN solicitado_por VARCHAR(200);
