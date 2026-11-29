-- Continuity of a comic: where the fixed objects of the location are, which side each panel's camera faces, and how
-- each visible character looks in this scene.
alter table comic
	add column room_layout text;

alter table comic_panel
	add column camera_facing text;

-- A character's look in one comic's scene, from the script. When it differs from the character's portrait, a
-- reference image of the look is drawn once (status set) and used in every panel instead of the portrait; status is
-- null when the portrait already fits or the character has none.
create table comic_character_look (
	id bigserial primary key,
	comic_id bigint not null references comic (id) on delete cascade,
	book_id bigint not null references book (id) on delete cascade,
	character_id bigint not null references book_character (id) on delete cascade,
	outfit text,
	features text,
	props text,
	differs_from_reference boolean not null default false,
	body_differs boolean not null default false,
	source_portrait_id bigint references character_portrait (id) on delete set null,
	status varchar(16),
	file_name text,
	mime_type varchar(64),
	model text,
	input_tokens bigint not null default 0,
	output_tokens bigint not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now(),
	unique (comic_id, character_id)
);
