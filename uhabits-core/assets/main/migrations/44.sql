create table categories (
    id integer primary key autoincrement,
    name text not null,
    position integer not null default 0,
    collapsed integer not null default 0
);
create table habit_categories (
    habit integer not null references Habits(id) on delete cascade,
    category integer not null references categories(id) on delete cascade,
    position integer not null default 0,
    primary key (habit, category)
);
create index idx_habit_categories_category on habit_categories(category);
insert into categories(name, position) select c, 0 from (select distinct trim(category) as c from Habits where trim(category) <> '') order by lower(c), c;
update categories set position = id - 1;
insert into habit_categories(habit, category, position) select h.id, c.id, 0 from Habits h join categories c on c.name = trim(h.category);
