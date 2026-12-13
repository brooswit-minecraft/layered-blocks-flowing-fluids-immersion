bump: patch

### Fixed
- An already-layered Layered Slopes block no longer takes part in flowing-fluid erosion at all:
  block ID, layer count, anchor and migrated snow state now survive untouched regardless of how
  much flowing fluid touches it, even at the thinnest (1-layer) count. Only a full block's first
  conversion hit into a 15-layer layered block remains eligible, kept as the existing positive
  control.
