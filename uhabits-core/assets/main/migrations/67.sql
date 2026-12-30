create table uncategorized_category (
    id integer primary key check (id = 1),
    name text not null default '',
    position integer not null default 0);
