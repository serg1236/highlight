-- The image model a comic is drawn with, and the comic it was redrawn from (its script is a copy of that comic's).
alter table comic
	add column image_model text,
	add column source_comic_id bigint references comic (id) on delete set null;
