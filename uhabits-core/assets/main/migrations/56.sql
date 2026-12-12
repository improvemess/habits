create table ShareWriters (
    share text not null,
    server_url text not null,
    friendship_id text not null,
    person_id text not null,
    granted_at integer not null,
    max_days_back integer not null default 2,
    primary key (server_url, share, friendship_id));
create table InboundWrites (
    request_id text primary key not null,
    share text not null,
    habit_uuid text not null,
    friendship_id text not null,
    sender_identity_id text not null,
    date integer not null,
    prev_value integer,
    prev_time integer,
    new_value integer,
    new_time integer,
    status text not null,
    reason text,
    created_at integer not null,
    received_at integer not null,
    applied_at integer,
    undone_at integer,
    acked_at integer);
create index idx_inbound_writes_habit on InboundWrites(habit_uuid, date);
