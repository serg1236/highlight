-- The check-and-repair loop of panels: every drawing of a panel image is an attempt, reviewed against the panel's
-- checklist; the image keeps the best-scored drawing. Attempts keep no image files, only their verdicts and costs.
alter table comic_panel_image
	add column review_score int,
	add column attempts int not null default 1;

create table comic_panel_attempt (
	id bigserial primary key,
	image_id bigint not null references comic_panel_image (id) on delete cascade,
	attempt int not null,
	-- GENERATE (first drawing), EDIT (fixed by editing the previous drawing) or REDRAW (drawn again with its faults)
	action varchar(16) not null,
	-- null when the review failed
	score int,
	critical boolean,
	-- one line per checklist item: "id: PASS" or "id: FAIL SEVERITY - note"
	review text,
	repair text,
	image_cost_usd numeric(12, 6) not null default 0,
	review_cost_usd numeric(12, 6) not null default 0,
	created_at timestamptz not null default now(),
	unique (image_id, attempt)
);
