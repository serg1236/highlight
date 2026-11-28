-- Phase three: comics drawn from one scene. A comic has an empty background image (the location without people)
-- and 2-10 panels; each panel keeps its script (who is visible, the dialog lines it shows) and every image version
-- drawn for it. Consumers use the highest READY version of a panel.
create table comic (
	id bigserial primary key,
	book_id bigint not null references book (id) on delete cascade,
	scene_id bigint references book_scene (id) on delete set null,
	user_prompt text,
	requested_panel_count int,
	selection_reason text,
	status varchar(32) not null,
	script_model text,
	background_description text,
	background_status varchar(16) not null,
	background_file_name text,
	background_mime_type varchar(64),
	style_id bigint references image_style (id) on delete set null,
	input_tokens bigint not null default 0,
	output_tokens bigint not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	image_cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now()
);

create index ix_comic_book on comic (book_id);
create index ix_comic_status on comic (status);

create table comic_panel (
	id bigserial primary key,
	comic_id bigint not null references comic (id) on delete cascade,
	panel_index int not null,
	shot varchar(32) not null,
	aspect varchar(16) not null,
	composition text not null,
	extras text,
	source_quote text,
	source_start int,
	source_end int,
	unique (comic_id, panel_index)
);

-- A named character visible in a panel, referred to in the image prompt by its label (A, B, C). character_id is
-- null when the script's name matches no character of the book.
create table comic_panel_character (
	id bigserial primary key,
	panel_id bigint not null references comic_panel (id) on delete cascade,
	label varchar(4) not null,
	name text not null,
	character_id bigint references book_character (id) on delete set null,
	portrait_id bigint references character_portrait (id) on delete set null,
	pose text,
	-- English looks used when there is no portrait, so every panel draws the person the same way.
	description text,
	unique (panel_id, label)
);

-- A verbatim dialog line of a panel; offsets are null when the quote could not be located in the book text.
create table comic_panel_line (
	id bigserial primary key,
	panel_id bigint not null references comic_panel (id) on delete cascade,
	line_index int not null,
	speaker_character_id bigint references book_character (id) on delete set null,
	speaker_name text,
	text text not null,
	start_offset int,
	end_offset int,
	unique (panel_id, line_index)
);

create table comic_panel_image (
	id bigserial primary key,
	panel_id bigint not null references comic_panel (id) on delete cascade,
	comic_id bigint not null references comic (id) on delete cascade,
	book_id bigint not null references book (id) on delete cascade,
	version int not null,
	status varchar(16) not null,
	user_prompt text,
	file_name text,
	mime_type varchar(64),
	model text,
	input_tokens bigint not null default 0,
	output_tokens bigint not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now(),
	unique (panel_id, version)
);

create index ix_comic_panel_image_comic on comic_panel_image (comic_id);
create index ix_comic_panel_image_status on comic_panel_image (status);
