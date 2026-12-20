-- =====================================================================
--  V4: división de la empresa a la que pertenece cada campaña (ASSET, ACTIVITY o SEP)
--  y su vehículo.
--  Define de qué tabla de la base analítica sale su planta activa. Las operaciones
--  que ya existían quedan sin división hasta que se elija en la pestaña General.
-- =====================================================================
ALTER TABLE operacion ADD COLUMN division VARCHAR(20);

-- Valor de la columna VEHICULO de la tabla de la división que corresponde a esta campaña.
ALTER TABLE operacion ADD COLUMN vehiculo VARCHAR(200);
