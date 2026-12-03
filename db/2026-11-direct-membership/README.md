# Database update: direct membership

Only direct membership (`usuario_local`) now gives access to a space. Being in a band no longer
does. Databases created before this change need it once. New databases do not.

Without it, people who only had access through a band lose it. Space admins keep their access,
but are missing from membership lists and full-day approvals.

The scripts have been tested on H2, the test database, **not on MySQL**.

1. Back up the database.
2. Run `1-review.sql`. It only reads.
   - **A** lists who will get direct membership. For anyone who should not, remove them from
     the band first.
   - **B** lists existing memberships. People who got in through the old open join are here
     and look like everyone else. Remove those who should not be in the space, both from
     `usuario_local` and from that space's bands.
3. Run `2-apply.sql`. Removing someone only from `usuario_local` and not from the space's bands
   would give them the membership back at this step.

With Docker Compose and the default demo values, from the repository root:

```bash
docker compose up -d mysql
docker compose exec -T mysql sh -c 'mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" --table' \
  < db/2026-11-direct-membership/1-review.sql
```

Use the same command with `2-apply.sql` for step 3.
