-- Audio narration of comics. The script adds a narrator's passage per panel (spoken only, never lettered) and a
-- delivery direction per dialog line; every character keeps one voice for all its comics. Each spoken segment of a
-- comic (a panel's narration or one dialog line) has at most one audio clip, regenerated when its text changes.
alter table comic_panel add column narration text;

alter table comic_panel_line add column delivery text;

alter table book_character add column voice_id text;

create table comic_audio_clip (
	id bigserial primary key,
	comic_id bigint not null references comic (id) on delete cascade,
	book_id bigint not null references book (id) on delete cascade,
	panel_id bigint not null references comic_panel (id) on delete cascade,
	-- Null for the panel's narration.
	line_index int,
	voice_id text not null,
	model text not null,
	-- SHA-256 of voice, model, delivery and spoken text; a different hash means the clip is out of date.
	text_hash varchar(64) not null,
	status varchar(16) not null,
	file_name text,
	mime_type varchar(64),
	duration_ms int,
	characters int not null default 0,
	cost_usd numeric(12, 6) not null default 0,
	error_message text,
	created_at timestamptz not null default now(),
	updated_at timestamptz not null default now()
);

-- One clip per dialog line and one narration clip per panel (partial indexes, as nulls are distinct in a unique key).
create unique index ux_comic_audio_clip_line on comic_audio_clip (panel_id, line_index) where line_index is not null;
create unique index ux_comic_audio_clip_narration on comic_audio_clip (panel_id) where line_index is null;

create index ix_comic_audio_clip_comic on comic_audio_clip (comic_id);
create index ix_comic_audio_clip_status on comic_audio_clip (status);
