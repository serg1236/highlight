-- Where speech bubbles can go in a drawn panel: the largest low-detail rectangle of the image, as fractions of its
-- width and height from the top-left corner. Null when none was found.
alter table comic_panel_image
	add column bubble_x double precision,
	add column bubble_y double precision,
	add column bubble_width double precision,
	add column bubble_height double precision;
