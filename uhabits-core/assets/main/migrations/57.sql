alter table FriendShares add column can_write integer not null default 0;
create table OutboundWrites (
    request_id text primary key not null,
    server_url text not null,
    share text not null,
    date integer not null,
    op text not null,
    state text not null,
    value real,
    time_of_day integer,
    created_at integer not null,
    expires_at integer not null,
    submitted_at integer,
    status text,
    reason text,
    applied_value real);
