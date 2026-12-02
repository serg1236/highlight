-- Deleting a book failed with "insert or update on table comic_panel_character violates foreign key constraint
-- comic_panel_character_panel_id_fkey". Every foreign key already cascades or sets null; the failure is PostgreSQL's:
-- when one delete reaches a row through two ON DELETE SET NULL keys, the second update re-checks every foreign key
-- of that row (its first update made it a row of the running transaction), and by then the row's parent (its panel)
-- is already deleted, though the cascade that deletes the row itself has not run yet.
--
-- Deferring the checks of the tables with two or more SET NULL keys moves them to commit, when the row is gone and
-- the check is skipped. Only the checks are deferred: ON DELETE CASCADE and SET NULL still run at once.
alter table comic_panel_character
	alter constraint comic_panel_character_panel_id_fkey deferrable initially deferred,
	alter constraint comic_panel_character_character_id_fkey deferrable initially deferred,
	alter constraint comic_panel_character_portrait_id_fkey deferrable initially deferred;

alter table book_scene
	alter constraint book_scene_book_id_fkey deferrable initially deferred,
	alter constraint book_scene_chapter_id_fkey deferrable initially deferred,
	alter constraint book_scene_location_id_fkey deferrable initially deferred;

alter table comic
	alter constraint comic_book_id_fkey deferrable initially deferred,
	alter constraint comic_scene_id_fkey deferrable initially deferred,
	alter constraint comic_source_comic_id_fkey deferrable initially deferred,
	alter constraint comic_style_id_fkey deferrable initially deferred;

alter table character_portrait
	alter constraint character_portrait_book_id_fkey deferrable initially deferred,
	alter constraint character_portrait_character_id_fkey deferrable initially deferred,
	alter constraint character_portrait_parent_id_fkey deferrable initially deferred,
	alter constraint character_portrait_style_id_fkey deferrable initially deferred;
