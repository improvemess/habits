alter table FriendShares add column key_revision integer not null default 1;
alter table FriendShares add column friendship_id text;
