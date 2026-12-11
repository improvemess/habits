create table habit_lists (
    id integer primary key autoincrement,
    name text not null,
    position integer not null default 0
);
insert into habit_lists(id, name, position) values (1, 'Habits', 0);
alter table Habits add column list_id integer not null default 1;
