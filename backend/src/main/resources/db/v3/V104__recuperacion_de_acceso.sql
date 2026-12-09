-- No modifica las contraseñas ni presupone que un correo existente esté verificado.
ALTER TABLE usuarios ADD COLUMN email_verificado_at timestamptz;
ALTER TABLE usuarios ADD CONSTRAINT ck_email_verificado CHECK
 (email_verificado_at IS NULL OR nullif(btrim(email),'') IS NOT NULL);
CREATE UNIQUE INDEX uq_email_recuperacion_verificado ON usuarios(lower(email))
 WHERE email_verificado_at IS NOT NULL;

CREATE TABLE identidad_codigos (
 id uuid PRIMARY KEY,
 usuario_id bigint NOT NULL REFERENCES usuarios ON DELETE RESTRICT,
 finalidad varchar(25) NOT NULL CHECK(finalidad IN ('VERIFICAR_CORREO','RECUPERAR_CLAVE')),
 email_destino varchar(150) NOT NULL,
 codigo_mac bytea NOT NULL CHECK(octet_length(codigo_mac)=32),
 version_acceso bigint NOT NULL,
 intentos smallint NOT NULL DEFAULT 0 CHECK(intentos BETWEEN 0 AND 5),
 creado_at timestamptz NOT NULL DEFAULT now(),
 vence_at timestamptz NOT NULL,
 consumido_at timestamptz,
 CHECK(vence_at>creado_at)
);
CREATE INDEX idx_identidad_codigos_usuario ON identidad_codigos(usuario_id,finalidad,creado_at DESC);

CREATE TABLE identidad_correo_cola (
 id uuid PRIMARY KEY REFERENCES identidad_codigos ON DELETE CASCADE,
 contenido_cifrado bytea,
 estado varchar(15) NOT NULL DEFAULT 'PENDIENTE'
 CHECK(estado IN ('PENDIENTE','ENVIANDO','ENVIADO','ERROR')),
 intentos smallint NOT NULL DEFAULT 0 CHECK(intentos BETWEEN 0 AND 3),
 disponible_at timestamptz NOT NULL DEFAULT now(),
 tomado_at timestamptz,
 lease_id uuid,
 ultimo_error varchar(30),
 enviado_at timestamptz,
 CHECK(estado NOT IN ('PENDIENTE','ENVIANDO') OR contenido_cifrado IS NOT NULL)
);
CREATE INDEX idx_identidad_correo_pendiente ON identidad_correo_cola(disponible_at)
 WHERE estado IN ('PENDIENTE','ENVIANDO');

CREATE TABLE identidad_limites (
 clave varchar(100) PRIMARY KEY,
 ventana_at timestamptz NOT NULL,
 contador integer NOT NULL CHECK(contador>0),
 ultimo_at timestamptz NOT NULL
);
-- Estos registros de seguridad son transitorios: nunca se copian a la auditoría de negocio.
