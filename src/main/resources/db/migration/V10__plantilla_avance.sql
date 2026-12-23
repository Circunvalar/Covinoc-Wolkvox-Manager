-- Plantilla del mensaje del avance preview en Teams (JSON del editor). Vacía = diseño de fábrica.
ALTER TABLE operacion ADD COLUMN avance_plantilla VARCHAR(100000);
