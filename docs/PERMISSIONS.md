# Permissions

Who may do what in the API. The rules live in
[`PermisosService`](../src/main/java/com/example/demo/service/PermisosService.java) and the
controllers, and are tested in
[`PermissionsSecurityTest`](../src/test/java/com/example/demo/security/PermissionsSecurityTest.java).
Change this file together with them.

Refusals that depend on the current data answer `409` with the reason in `error`.
See also [Known gaps](#known-gaps).

Databases created before direct membership need a
[one-time update](../db/2026-11-direct-membership/README.md).

## General

- Only `/api/auth/**` and `/` are public. Every other request needs a valid token (`401` without one).
- A logged-in user without permission gets `403`.
- There is no global administrator.
- The acting user always comes from the token. Where a path contains the caller's own ID, it
  must match the token.
- Lists marked **filtered** answer `200` and leave out what the caller may not see.

## Terms

| Term | Meaning |
|---|---|
| Space member | Belongs to a space (*local*): is listed in `usuario_local`. Being in a band never makes someone a space member |
| Space admin | The `admin` of the space, who rents it. Always counts as a space member |
| Band member | Listed in the band's members **and** a member of the band's space. A band has one space, and no admin of its own |
| Item manager | The personal owner, or any member of the owning band. Old items with neither use the deprecated `usuario` field |
| Loan manager | The lender, or a manager of the lent item |
| Loan party | A loan manager, the borrowing user, or a member of the borrowing band |

## Users (`/api/usuarios`)

| Action | Allowed |
|---|---|
| List, view by ID | Yourself and the people who share a space with you (a space's admin counts as a member). For anyone else the list leaves them out and the ID answers `404`, as if they did not exist |
| Find by email | Any logged-in user, with the exact address. This is how an admin invites someone who shares no space with them |
| Update name or surname | The account owner |
| Change email or password | The account owner, sending `contraseniaActual` (the current password). Without it, or with a wrong one: `403` and nothing changes. Sending the email you already have is not a change |
| Delete | The account owner, sending `{"contraseniaActual": "..."}` as the body of the `DELETE`. The password is checked before anything else, so without it nobody learns why the account could not be deleted |

Deleting an account never deletes a space or anyone else's items. It is refused (`409`) while
the person administers a space, or while bands, bookings, loans, notifications or other records
are still linked to the account. Deleting it also deletes the person's own items.

Users are created only through `/api/auth/register`.

**Sessions.** Every account has a `token_version` (never sent to clients), and every token carries
the version it was issued with. Changing the password raises the version, so all earlier
tokens, on every device and including the one that made the change, stop working (`401`) and
the person logs in again. Changing the name or email does not. Tokens issued before versions
existed count as version 0, so deploying this logs nobody out. Tokens still expire after 10 hours.
Databases need one new column: see the [update note](../db/2026-12-token-version/README.md).

## Spaces (`/api/locales`)

| Action | Allowed |
|---|---|
| List, view | Any logged-in user. The member list (with emails) and the admin's email are included only for people in the space; everyone else gets `usuarioLocales: []` and the admin without `email` |
| List by admin | That admin |
| Create | Any logged-in user, who becomes its admin and first member |
| Rename, recolour, delete | Space admin. See [Deleting a space](#deleting-a-space) |
| Transfer the admin role | Space admin, to another member (`409` otherwise). The previous admin stays as a member |
| Add a user | Space admin |
| Remove a user | Space admin, or the user themselves |

### Deleting a space

Refused (`409`) while the space holds, or is the home of, items belonging to anyone but the
admin, bands included. It is also refused while bands, bookings, loans or items are still
linked to it. The admin's own items that are in the space are deleted with it.

## Memberships (`/api/usuario-locales`)

| Action | Allowed |
|---|---|
| List all | Filtered to the caller's spaces |
| List by user | That user |
| List by space | Space members |
| Create | Space admin |
| Delete | Space admin, or the user themselves |

Besides the space admin adding someone, the way into a space is to accept the admin's invitation.

### Leaving a space

Leaving and being removed work the same way, through either endpoint. The admin cannot leave
or be removed (`409`) until they transfer the role.

- The person leaves the space's bands.
- Their personal bookings there that have not started are cancelled (`CANCELADA`).
- Band bookings stay, but they can no longer edit or delete them.
- They are no longer asked to approve bookings there. A booking that was only waiting for them
  can become `APROBADA`.
- Pending invitations to that space are deleted.
- Loans stay as they were.
- Their own items stay registered in the space and remain theirs: only they can manage them,
  including moving them to another of their spaces or deleting them.

## Bands (`/api/bandas`)

| Action | Allowed |
|---|---|
| List, view, list by space, search | Any logged-in user. `miembros` (with emails) is filled only for people in the band's space; everyone else gets `[]` |
| Create | Space members, in their space. The creator is the only member |
| Edit, delete | Band members, or the admin of the band's space. A band with items, bookings or loans cannot be deleted (`409`) |
| Move to another space | As for editing, and the caller must be the admin of the target space. Every band member must already belong to it (`409`) |
| Add a member | Band members, or the space admin. The person added must already belong to the space (`409`) |
| Remove a member | Band members, the space admin, or the person themselves |

There is no way to join a band on your own.

## Items (`/api/items`)

| Action | Allowed |
|---|---|
| List all | Filtered to items the caller manages, or whose original or current space they belong to |
| View | Same rule as the list |
| List by space | Space members |
| List by user, by borrower, or from the user's spaces | That user |
| Create | For yourself or a band you belong to, in spaces you belong to |
| Edit | Item manager. The owner cannot be changed. A new space must be one the caller belongs to |
| Delete | Item manager |

The space admin and other space members cannot edit or delete someone else's item.

## Loans (`/api/prestamos`)

| Action | Allowed |
|---|---|
| List all, by item, by status, overdue | Filtered to loans the caller is a party to |
| View | Loan party |
| List by lender or borrowing user | That user |
| List by borrowing band | Band members |
| Create | Item manager. The caller is the lender and the origin is the item's original space |
| Edit, return, delete | Loan manager. The borrower cannot |
| Report it returned (`POST /{id}/aviso-devolucion`) | The borrower: the receiving user or a member of the receiving band. Not the lender. The loan stays open |
| Mark overdue loans | Changes only loans the caller is a party to |

Every day at 10:00 the backend marks active loans past their return date as overdue and
notifies the item's managers once. An overdue loan still counts as lent and can be returned.
Each loan in a response carries `puedeGestionar`: whether the caller can return or delete it (they
lent it, or they manage the item). The loans page shows the return and delete buttons from that
flag, so a member of the band that owns the item can act on an overdue loan someone else made.

The borrower cannot close a loan, because closing it frees the item and stops the overdue notices. Instead they
press "Ya lo he devuelto", which notifies the lender and the item's managers (each once, even if they are the same
person) and changes nothing else. The loan is closed when one of them confirms with return. A loan that is already
returned answers 400.

Editing changes only the expected return date, status and notes. The borrower and the
destination space of a new loan can be any existing ones.

## Bookings (`/api/reservas`)

| Action | Allowed |
|---|---|
| List all, by status | Filtered to the caller's own, their spaces' and their bands' bookings |
| View, view approvals | Same rule as the list |
| List by space | Space members |
| List by user, shared, calendar, pending approvals | That user. Shared returns the same bookings as List all, including ones with no space |
| Create | In your own name, for a space you belong to and a band you are in |
| Edit | The creator, while they belong to the booking's space. A new space or band must be one the caller belongs to |
| Delete (cancel) | The creator, while they belong to the booking's space, or the space admin |
| Answer an approval | The user who was asked, while they belong to the space. Not for cancelled bookings (`400`) |

The creator and status cannot be set by the client. An edit that would need a new full-day
rehearsal approval (becoming one, changing space, or extending its hours) returns `409`.

## Invitations (`/api/invitaciones`)

| Action | Allowed |
|---|---|
| List all, by status | Filtered to invitations the caller sent or received |
| View | Sender, recipient, or space admin |
| List sent or received | That user |
| List by space | Space admin |
| Send | Space admin, in their own name |
| Answer | Recipient, once: `ACEPTADA` or `RECHAZADA` (`400` for anything else, `409` if already answered) |
| Delete | Sender, or space admin |

Accepting makes the recipient a space member. It answers `409` if the sender is not the space
admin, as with invitations sent before this rule.

## Notifications (`/api/notifications`)

| Action | Allowed |
|---|---|
| List, count, mark read, delete | The recipient |
| View by ID | Not implemented (`501`) |

## Known gaps

1. **Most accounts cannot be deleted.** Anyone with a band, booking, loan or notification gets
   `409`, and there is no way yet to remove all of those records.
2. **Spaces and bands with history are hard to delete.** Past bookings and loans block the
   deletion, and only a loan's managers can delete it.
3. **The space admin controls band membership**, so they could add themselves to a band and
   then manage its items.
4. **Cancelling a booking only notifies people when it belongs to a band.**
5. **Anyone can check whether an email address is registered**, and get the person's name and
   ID, through `GET /api/usuarios/email/{email}`, and registration is open. Invitations also
   show the sender's email to the person invited. Spaces and bands hide their members and the
   admin's email from people outside the space, and the user list only holds people who share
   a space with you.
6. **No limit on login attempts**, nor on attempts at the current password in the checks above,
   and login says whether an email is registered (`Usuario no encontrado` versus
   `Contraseña incorrecta`).
