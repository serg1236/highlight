-- Phase two: reference portraits of characters, the art styles they are drawn in, and image cost per book.
alter table book add column image_cost_usd numeric(12, 6) not null default 0;

create table image_style (
	id bigserial primary key,
	name text not null unique,
	prompt text not null,
	created_at timestamptz not null default now()
);

insert into image_style (name, prompt) values ('default', 'Graphic novel comic page in a whimsical middle-grade/YA indie comic style, clean hand-inked linework with slight line-weight variation, fine hatching for fur and fabric texture, stippled dotted foliage, soft flat digital coloring with simple cel shading and subtle gradients, muted earthy palette of sage green, dusty mauve, mustard ochre, terracotta and pale mint, warm ambient light, matte printed paper texture. Characters with large round wide-set eyes with tiny dot pupils.');

-- One row per generated image. A slot is (character_id, story_offset): offset 0 is the base portrait, any other
-- offset is a look valid from that point of the story. Every user edit adds the next version of its slot.
create table character_portrait (
	id bigserial primary key,
	book_id bigint not null references book (id) on delete cascade,
	character_id bigint not null references book_character (id) on delete cascade,
	parent_id bigint references character_portrait (id) on delete set null,
	style_id bigint references image_style (id) on delete set null,
	kind varchar(16) not null,
	status varchar(16) not null,
	story_offset int not null,
	version int not null,
	description text,
	user_prompt text,
	invented boolean not null default false,
	file_name text,
	mime_type varchar(64),
	model text,
	input_tokens bigint not null default 0,
	output_tokens bigint not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now(),
	unique (character_id, story_offset, version)
);

create index ix_character_portrait_book on character_portrait (book_id);
create index ix_character_portrait_status on character_portrait (status);
