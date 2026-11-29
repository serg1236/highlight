-- A comic may show several places (a character leaves the room and comes back) and one place from several sides (a
-- reverse shot), so the single background of a comic becomes one plate per view: a location seen from one side.
-- Every panel names its location and the side its camera faces, and is drawn with the plate of that view.

-- A place the comic's panels play in, from the script.
create table comic_location (
	id bigserial primary key,
	comic_id bigint not null references comic (id) on delete cascade,
	location_index int not null,
	name text,
	description text not null,
	room_layout text,
	unique (comic_id, location_index)
);

-- An empty plate of one location seen from one side. A plate of a secondary side is drawn from the location's
-- primary plate (source_background_id), so both show one room.
create table comic_background (
	id bigserial primary key,
	comic_id bigint not null references comic (id) on delete cascade,
	book_id bigint not null references book (id) on delete cascade,
	location_index int not null,
	facing varchar(8) not null,
	source_background_id bigint references comic_background (id) on delete set null,
	status varchar(16) not null,
	file_name text,
	mime_type varchar(64),
	model text,
	input_tokens bigint not null default 0,
	output_tokens bigint not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now(),
	unique (comic_id, location_index, facing)
);

create index ix_comic_background_status on comic_background (status);

alter table comic_panel
	add column location_index int not null default 0,
	add column background_id bigint references comic_background (id) on delete set null;

-- The free-text side becomes one of BACK, FRONT, LEFT, RIGHT.
update comic_panel
set camera_facing = case
	when camera_facing ilike '%front%' or camera_facing ilike '%behind%' then 'FRONT'
	when camera_facing ilike '%back%' or camera_facing ilike '%ahead%' then 'BACK'
	when camera_facing ilike '%left%' then 'LEFT'
	when camera_facing ilike '%right%' then 'RIGHT'
	end
where camera_facing is not null;

alter table comic_panel
	alter column camera_facing type varchar(8);

-- Existing comics keep their single background as the back-wall plate of their only location.
insert into comic_location (comic_id, location_index, description, room_layout)
select id, 0, background_description, room_layout
from comic
where background_description is not null;

insert into comic_background (comic_id, book_id, location_index, facing, status, file_name, mime_type, model,
							  created_at, updated_at)
select id, book_id, 0, 'BACK', background_status, background_file_name, background_mime_type, image_model,
	   created_at, updated_at
from comic
where background_status = 'READY';

update comic_panel panel
set background_id = background.id
from comic_background background
where background.comic_id = panel.comic_id
  and (panel.camera_facing is null or panel.camera_facing <> 'FRONT');

alter table comic
	drop column background_description,
	drop column background_status,
	drop column background_file_name,
	drop column background_mime_type,
	drop column room_layout;
