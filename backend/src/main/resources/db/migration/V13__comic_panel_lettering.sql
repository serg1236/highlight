-- The reader's lettering of one image version: a bubble per dialog line (its text plus geometry as fractions of the
-- image) or, for an image without a bubble area, the edited caption text per line. Null until the reader edits it.
alter table comic_panel_image add column lettering jsonb;
