CREATE TABLE claves_idempotencia (
    clave VARCHAR(200) PRIMARY KEY,
    huella CHAR(64) NOT NULL,
    respuesta_json TEXT,
    location VARCHAR(255),
    status_code SMALLINT,
    creada_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ck_idempotencia_respuesta_completa
    CHECK (
        (respuesta_json IS NULL AND location IS NULL AND status_code IS NULL)
        OR
        (respuesta_json IS NOT NULL AND location IS NOT NULL AND status_code IS NOT NULL)
    )
);