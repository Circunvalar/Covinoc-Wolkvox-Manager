-- =====================================================================
--  V9: avance de campañas preview (Excel y tabla en Teams).
--  Por campaña: si entra en el avance general y cómo se cargó la base
--  (DETECTAR, ASIGNADA o FREE). Por operación: envío automático a Teams.
-- =====================================================================
ALTER TABLE campana ADD COLUMN en_avance BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE campana ADD COLUMN modo_avance VARCHAR(20) DEFAULT 'DETECTAR' NOT NULL;

ALTER TABLE operacion ADD COLUMN avance_automatico BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE operacion ADD COLUMN avance_cada_minutos INT DEFAULT 60 NOT NULL;
ALTER TABLE operacion ADD COLUMN avance_hora_inicio VARCHAR(5) DEFAULT '07:00' NOT NULL;
ALTER TABLE operacion ADD COLUMN avance_hora_fin VARCHAR(5) DEFAULT '19:00' NOT NULL;
ALTER TABLE operacion ADD COLUMN avance_webhook_cifrado VARCHAR(4000);
ALTER TABLE operacion ADD COLUMN avance_ultimo_envio TIMESTAMP;
ALTER TABLE operacion ADD COLUMN avance_ultimo_resultado VARCHAR(1000);
