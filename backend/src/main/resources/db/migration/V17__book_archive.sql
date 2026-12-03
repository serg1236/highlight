-- When the book was put into the archive; null while it is on the shelf. An archived book is read-only.
alter table book add column archived_at timestamptz;
