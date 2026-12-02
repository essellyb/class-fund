-- Full name is now a login identifier, so two members cannot share one (ignoring case).
-- Fails if duplicates already exist. Find them first with:
--   select lower(full_name), count(*) from members group by 1 having count(*) > 1;
create unique index uq_members_full_name_lower on members (lower(full_name));