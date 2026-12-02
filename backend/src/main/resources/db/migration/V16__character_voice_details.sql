-- What a character's voice is and why it was chosen, shown on the character pages. A voice is picked by Claude from
-- the ElevenLabs voice library (reason set) or, as a fallback, from the configured pools (reason null). The greeting
-- is the test phrase in the book's language; its synthesized audio is cached in voice_sample_file.
alter table book_character add column voice_name text;

alter table book_character add column voice_description text;

alter table book_character add column voice_reason text;

alter table book_character add column voice_prompt text;

alter table book_character add column voice_greeting text;

alter table book_character add column voice_sample_file text;
