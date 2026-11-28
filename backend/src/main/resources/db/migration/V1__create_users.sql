-- Accounts (specs/002-user-auth/data-model.md, User). The only durable data in this feature.
create table users (id uuid primary key, email varchar(254) not null, password_hash text not null, created_at timestamptz not null default now());

-- Addresses that differ only in letter case are the same account.
create unique index users_email_lower_key on users (lower(email));
