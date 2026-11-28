# Permissions

Who may do what in the API. The rules live in
[`PermisosService`](../src/main/java/com/example/demo/service/PermisosService.java) and the
controllers, and are tested in
[`PermissionsSecurityTest`](../src/test/java/com/example/demo/security/PermissionsSecurityTest.java).
Change this file together with them.

Some admin rules are still to be built. See [Known gaps](#known-gaps).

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
| List, view, find by email | Any logged-in user |
| Update, delete | The account owner |

Users are created only through `/api/auth/register`.

## Spaces (`/api/locales`)

| Action | Allowed |
|---|---|
| List, view | Any logged-in user |
| List by admin | That admin |
| Create | Any logged-in user, who becomes its admin and first member |
| Rename, recolour, delete | Space admin. The admin cannot be changed |
| Add a user | Space admin |
| Remove a user | Space admin, or the user themselves |

## Memberships (`/api/usuario-locales`)

| Action | Allowed |
|---|---|
| List all | Filtered to the caller's spaces |
| List by user | That user |
| List by space | Space members |
| Create | Space admin |
| Delete | Space admin, or the user themselves |

Besides the space admin adding someone, the way into a space is to accept the admin's invitation.
Someone removed from a space loses the rights that came from its bands.

## Bands (`/api/bandas`)

| Action | Allowed |
|---|---|
| List, view, list by space, search | Any logged-in user |
| Create | Space members, in their space. The creator is the only member |
| Edit, delete | Band members, or the admin of the band's space |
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
| Mark overdue loans | Changes only loans the caller is a party to |

Editing changes only the expected return date, status and notes. The borrower and the
destination space of a new loan can be any existing ones.

## Bookings (`/api/reservas`)

| Action | Allowed |
|---|---|
| List all, by status | Filtered to the caller's own, their spaces' and their bands' bookings |
| View, view approvals | Same rule as the list |
| List by space | Space members |
| List by user, shared, calendar, pending approvals | That user |
| Create | In your own name, for a space you belong to and a band you are in |
| Edit, delete | The creator. A new space or band must be one the caller belongs to |
| Answer an approval | The user who was asked |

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

1. **Leaving a space does not clean up.** The person stays listed in its bands. They have no
   rights through them, but still get band notifications. Their bookings there are not
   cancelled, and they can still change them.
2. **The admin role cannot be transferred**, and removing the admin's membership entry does
   not take away their access.
3. **The space admin cannot cancel other people's bookings.**
4. **Deleting a space can delete other people's items** that are in it. Deleting a user
   account can delete the spaces they administer.
5. **User, space and band lists are open** to every logged-in user, and their responses
   include email addresses.
