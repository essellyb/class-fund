-- Class Fund: initial schema.
-- Rules enforced here, not in the app: money is numeric, payments can only be
-- recorded for participants, nothing is deleted (payments are voided with a reason).

create table members (
                         id                 bigint generated always as identity primary key,
                         full_name          text        not null check (length(trim(full_name)) > 0),
                         phone              text        not null unique,
                         email              text        unique,
                         password_hash      text,
                         role               text        not null default 'MEMBER' check (role in ('ADMIN', 'MEMBER')),
                         status             text        not null default 'INVITED' check (status in ('INVITED', 'ACTIVE', 'DISABLED')),
                         chat_muted         boolean     not null default false,
                         invite_token_hash  text        unique,
                         invite_expires_at  timestamptz,
                         created_at         timestamptz not null default now(),
                         check (status <> 'ACTIVE' or password_hash is not null),
                         check ((invite_token_hash is null) = (invite_expires_at is null))
);

create table contributions (
                               id                bigint generated always as identity primary key,
                               title             text          not null check (length(trim(title)) > 0),
                               description       text,
                               type              text          not null check (type in ('FIXED', 'OPEN')),
                               amount_per_person numeric(12,2),
                               target_amount     numeric(12,2) check (target_amount > 0),
                               deadline          date,
                               visibility        text          not null check (visibility in ('FULL', 'TOTALS_ONLY')),
                               expenses_visible  boolean       not null default true,
                               status            text          not null default 'OPEN' check (status in ('OPEN', 'CLOSED')),
                               created_by        bigint        not null references members (id) on delete restrict,
                               created_at        timestamptz   not null default now(),
                               closed_at         timestamptz,
                               check ((type = 'FIXED' and amount_per_person > 0) or (type = 'OPEN' and amount_per_person is null)),
                               check ((status = 'CLOSED') = (closed_at is not null))
);
create index idx_contributions_status on contributions (status);

-- Who is part of a contribution. Excluded members have no row here.
create table contribution_participants (
                                           contribution_id bigint      not null references contributions (id) on delete restrict,
                                           member_id       bigint      not null references members (id) on delete restrict,
                                           added_at        timestamptz not null default now(),
                                           primary key (contribution_id, member_id)
);
create index idx_participants_member on contribution_participants (member_id);

create table payments (
                          id              bigint generated always as identity primary key,
                          contribution_id bigint        not null,
                          member_id       bigint        not null,
                          amount          numeric(12,2) not null check (amount > 0),
                          method          text          not null check (method in ('MOMO', 'CASH', 'BANK')),
                          momo_reference  text,
                          paid_on         date          not null,
                          note            text,
                          status          text          not null default 'ACTIVE' check (status in ('ACTIVE', 'VOIDED')),
                          void_reason     text,
                          voided_by       bigint        references members (id) on delete restrict,
                          voided_at       timestamptz,
                          recorded_by     bigint        not null references members (id) on delete restrict,
                          created_at      timestamptz   not null default now(),
    -- a payment can only belong to a participant of that contribution
                          foreign key (contribution_id, member_id)
                              references contribution_participants (contribution_id, member_id) on delete restrict,
                          check ((status = 'VOIDED') = (void_reason is not null and voided_by is not null and voided_at is not null))
);
create index idx_payments_contribution_member on payments (contribution_id, member_id);
create index idx_payments_member on payments (member_id);

create table expenses (
                          id              bigint generated always as identity primary key,
                          contribution_id bigint        not null references contributions (id) on delete restrict,
                          title           text          not null check (length(trim(title)) > 0),
                          amount          numeric(12,2) not null check (amount > 0),
                          spent_on        date          not null,
                          receipt_url     text,
                          status          text          not null default 'ACTIVE' check (status in ('ACTIVE', 'VOIDED')),
                          void_reason     text,
                          voided_by       bigint        references members (id) on delete restrict,
                          voided_at       timestamptz,
                          recorded_by     bigint        not null references members (id) on delete restrict,
                          created_at      timestamptz   not null default now(),
                          check ((status = 'VOIDED') = (void_reason is not null and voided_by is not null and voided_at is not null))
);
create index idx_expenses_contribution on expenses (contribution_id);

-- contribution_id null = the general class chat
create table messages (
                          id              bigint generated always as identity primary key,
                          contribution_id bigint      references contributions (id) on delete restrict,
                          sender_id       bigint      not null references members (id) on delete restrict,
                          body            text        not null check (length(trim(body)) > 0),
                          status          text        not null default 'VISIBLE' check (status in ('VISIBLE', 'REMOVED')),
                          removed_by      bigint      references members (id) on delete restrict,
                          created_at      timestamptz not null default now(),
                          check ((status = 'REMOVED') = (removed_by is not null))
);
create index idx_messages_thread on messages (contribution_id, created_at);

create table audit_log (
                           id          bigint generated always as identity primary key,
                           actor_id    bigint      not null references members (id) on delete restrict,
                           action      text        not null,
                           entity_type text        not null,
                           entity_id   bigint      not null,
                           details     jsonb,
                           created_at  timestamptz not null default now()
);
create index idx_audit_entity on audit_log (entity_type, entity_id);

-- Per participant, per contribution: what they paid and where they stand.
-- NOT filtered by viewer. The service layer must apply visibility rules.
create view member_contribution_totals as
select t.contribution_id,
       t.member_id,
       t.owed,
       t.paid,
       case
           when t.type = 'OPEN'            then case when t.paid > 0 then 'GIVEN' else 'NOT_GIVEN' end
           when t.paid = 0                 then 'UNPAID'
           when t.paid < t.owed            then 'PARTIAL'
           when t.paid = t.owed            then 'FULL'
           else 'OVERPAID'
           end as payment_status
from (
         select cp.contribution_id,
                cp.member_id,
                c.type,
                c.amount_per_person as owed,
                coalesce(sum(p.amount) filter (where p.status = 'ACTIVE'), 0)::numeric(12,2) as paid
         from contribution_participants cp
                  join contributions c on c.id = cp.contribution_id
                  left join payments p
                            on p.contribution_id = cp.contribution_id and p.member_id = cp.member_id
         group by cp.contribution_id, cp.member_id, c.type, c.amount_per_person
     ) t;