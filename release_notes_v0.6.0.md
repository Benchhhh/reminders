# Material Reminder v0.6.0

## Inline bottom bar (new setting: "Inline search and add")
- Search pill and the + button merge into one bottom group; the + segment closes the same FloatingActionButtonMenu as the large FAB (tap again to close).
- Flat facing edges like a segmented control: the pill squares off its outer end while the + segment keeps its rounded end and shrinks into a 4dp gap; left-handed mode mirrors everything.
- One coordinated motion: the width split springs (same spring as every bar animation) while the segment scales out in place — the pair reads as a single object, not two widgets moving on their own schedules.

## Completed & Deleted
- Completed and Deleted now live in one full-width button group under the lists, flat against each other like the inline bar. Opening one automatically collapses the other.
- Completed reminders that pass the auto-delete window move to the Deleted list instead of vanishing (soft delete with a `deletedAt` timestamp; DB v10 migration back-fills the countdown for existing rows).
- "Auto-delete completed reminders" setting (Off / 7 days / 30 days) now reschedules a WorkManager sweep whenever it changes; the sweep also runs on app start.
- Deleted rows render inert and can be purged for good with the trash icon.

## Settings polish
- All settings rows now use the same segmented list-item cards as the home screen lists.
- Value tags (Adaptive, Off, Line…) are vertically centered in their rows.

## Animation unification
- One shared spring family (damping 0.45) drives the inline width split, the classic pill clearance, and the large FAB's re-entry — inline and classic layouts now feel identical.
- The + segment and the large FAB shrink out of existence (no fade) from a pivot pinned to their painted center.
- Search collapse fires the moment the keyboard starts leaving (slide-out IMEs no longer wait for it to land).

## Stability
- Fixed a crash when tapping the search bar (spring overshoot drove a row weight to zero — weights are now floored at a positive sliver).
- Rounded-corner percent inputs are clamped against spring overshoot.
