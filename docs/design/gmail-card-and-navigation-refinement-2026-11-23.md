# Gmail card and bottom navigation refinement

**Status:** owner-approved product-scope exception, 23 Nov 2026.

## Scope

This exception covers two existing surfaces only: the optional Gmail inbox card and the shared
mobile bottom navigation. It does not add a destination, screen, message action, data source,
permission, or navigation behavior.

## Gmail inbox card

- Connected messages use quiet raised rows with a small sender initial, a legible sender line,
  the existing subject, and the existing Gmail date header. The initial is decorative and is
  omitted from accessibility semantics; the sender text remains the accessible label.
- The sender and subject hierarchy is enlarged from the legacy mock-preview scale. Long text
  stays bounded to one sender line and up to two subject lines; the date is kept to one line.
- `Connect Gmail` becomes a filled accent action. `Refresh` becomes the secondary accent action,
  and `Disconnect` remains available as a quiet outlined action. All three controls retain their
  existing actions and 48dp touch targets (connect is 50dp).
- Existing copy, `gmail.metadata` consent, direct Gmail API calls, header-only reads, and
  process-memory-only handling are unchanged. No message body, unread state, or other message
  property is invented.
- Added row background and border colors live in `ui/theme/Color.kt`; Gmail text styles live in
  `ui/theme/CardTypography.kt`.

## Bottom navigation

- Each destination keeps its current equal-width slot, label, icon, order, touch target, and click
  behavior. The icon-and-label group is vertically centered inside the existing 79dp bar.
- The selected destination is now marked in Compose semantics as selected in addition to its
  existing accent treatment.
- The bar surface, colors, icons, safe-area handling, and destination routing are unchanged.
