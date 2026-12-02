-- Who added a member. Null for members created before this migration and for the seeded admin.
alter table members add column invited_by bigint references members (id) on delete restrict;
create index idx_members_invited_by on members (invited_by, created_at);