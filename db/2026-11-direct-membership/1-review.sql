-- Paso 1 (solo lectura): revisar antes de ejecutar 2-apply.sql. Ver README.md de esta carpeta.

-- A. Quién recibirá pertenencia directa, y por qué.
SELECT u.id AS usuario_id, u.nombre, u.apellido, u.email,
       l.id AS local_id, l.nombre AS local, 'admin del local' AS motivo, '' AS banda
FROM local l
JOIN usuario u ON u.id = l.admin_id
WHERE NOT EXISTS (SELECT 1 FROM usuario_local ul
                  WHERE ul.usuario_id = l.admin_id AND ul.local_id = l.id)
UNION ALL
SELECT u.id, u.nombre, u.apellido, u.email,
       l.id, l.nombre, 'miembro de una banda', b.nombre
FROM banda_usuario bu
JOIN banda b ON b.id = bu.banda_id
JOIN local l ON l.id = b.local_id
JOIN usuario u ON u.id = bu.usuario_id
WHERE u.id <> l.admin_id
  AND NOT EXISTS (SELECT 1 FROM usuario_local ul
                  WHERE ul.usuario_id = u.id AND ul.local_id = l.id)
ORDER BY local_id, usuario_id;

-- B. Quién ya tiene pertenencia directa sin ser el admin. Aquí aparece también quien
--    entró con el antiguo "unirse" abierto: la base de datos no permite distinguirlo.
SELECT u.id AS usuario_id, u.nombre, u.apellido, u.email,
       l.id AS local_id, l.nombre AS local
FROM usuario_local ul
JOIN usuario u ON u.id = ul.usuario_id
JOIN local l ON l.id = ul.local_id
WHERE u.id <> l.admin_id
ORDER BY local_id, usuario_id;
