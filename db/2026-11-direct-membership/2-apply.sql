-- Paso 2: da pertenencia directa a los admins y a los miembros de bandas.
-- Ejecutar solo después de revisar 1-review.sql. Se puede ejecutar más de una vez.

INSERT INTO usuario_local (usuario_id, local_id)
SELECT l.admin_id, l.id
FROM local l
WHERE NOT EXISTS (SELECT 1 FROM usuario_local ul
                  WHERE ul.usuario_id = l.admin_id AND ul.local_id = l.id);

INSERT INTO usuario_local (usuario_id, local_id)
SELECT DISTINCT bu.usuario_id, b.local_id
FROM banda_usuario bu
JOIN banda b ON b.id = bu.banda_id
WHERE NOT EXISTS (SELECT 1 FROM usuario_local ul
                  WHERE ul.usuario_id = bu.usuario_id AND ul.local_id = b.local_id);
