create table EntryAmounts (
    id integer primary key autoincrement,
    habit integer not null references habits(id),
    timestamp integer not null,
    value integer not null,
    time_of_day integer);
create index idx_entry_amounts_habit on EntryAmounts(habit, timestamp);
