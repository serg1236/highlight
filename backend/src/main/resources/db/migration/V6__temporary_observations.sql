-- A temporary observation (an injury, blood, wet or torn clothes) lasts only until the end of its scene.
-- Rows extracted before this flag existed keep false, so their states never expire.
alter table character_observation add column temporary boolean not null default false;
