# Token version column

Changing a password now invalidates earlier tokens (see [PERMISSIONS.md](../../docs/PERMISSIONS.md)),
which needs one column on `usuario`.

The app is configured with `spring.jpa.hibernate.ddl-auto=update`, so it adds the column by
itself the first time it starts against an existing database. Existing accounts get `0`, the
same version their current tokens count as, so nobody is logged out.

If you apply schema changes by hand instead, run this once **before** starting the new version
(MySQL):

```sql
ALTER TABLE usuario ADD COLUMN token_version integer NOT NULL DEFAULT 0;
```

Check it with `SHOW COLUMNS FROM usuario LIKE 'token_version';`. Rolling back the app needs no
database change: the old version ignores the column.

Not run on the real MySQL yet; tested on H2 only. Take a backup first, as for the
[direct membership update](../2026-11-direct-membership/README.md).
