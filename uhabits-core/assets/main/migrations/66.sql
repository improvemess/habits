alter table Habits add column auto_pause text;
create table HabitAutoPauseDays (
    habit integer not null references habits(id),
    day integer not null,
    overridden integer not null default 0,
    primary key (habit, day));
